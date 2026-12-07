#include <stdio.h>
#include <string.h>
#include <math.h>
#include "freertos/FreeRTOS.h"
#include "freertos/task.h"
#include "freertos/event_groups.h"
#include "esp_wifi.h"
#include "esp_mac.h"
#include "esp_event.h"
#include "esp_log.h"
#include "esp_netif.h"
#include "esp_timer.h"
#include "nvs_flash.h"
#include "nvs.h"
#include "cJSON.h"
#include "lwip/sockets.h"
#include "lwip/inet.h"
#include "sdkconfig.h"
#include "app_state.h"
#include "ld2410b.h"
#include "ble_gatt.h"
#include "esp_ota_ops.h"
#include "esp_https_ota.h"
#include "driver/gpio.h"

static const char *TAG = "HS_MAIN";
const char *HS_FW_VERSION = "1.0.0";
hs_state_t g_state;
SemaphoreHandle_t g_state_mutex;

static EventGroupHandle_t s_wifi_eg;
#define WIFI_CONNECTED_BIT BIT0

#define CSI_MAX_SC 128
static float s_ema_amp[CSI_MAX_SC];
static bool s_ema_ready = false;
static volatile float s_motion_raw = 0;
static volatile float s_noise_floor = 0;
static volatile int64_t s_last_motion_us = 0;
static volatile uint8_t s_motion_hits = 0;
static volatile int8_t s_rssi = 0;
static volatile uint32_t s_csi_count = 0;
static volatile uint32_t s_csi_pps = 0;
static char s_server_ip[32] = CONFIG_HOMESENSE_SERVER_IP;
static char s_device_name[32] = {0};

const char *hs_get_device_name(void)
{
    return s_device_name[0] ? s_device_name : CONFIG_HOMESENSE_DEVICE_NAME;
}

static void load_config_from_nvs(void)
{
    nvs_handle_t h;
    if (nvs_open("hs", NVS_READONLY, &h) == ESP_OK) {
        size_t len = sizeof(s_server_ip);
        if (nvs_get_str(h, "srv_ip", s_server_ip, &len) == ESP_OK && len > 0) {
            ESP_LOGI("HS_MAIN", "server ip from NVS: %s", s_server_ip);
        }
        size_t dlen = sizeof(s_device_name);
        if (nvs_get_str(h, "dev_name", s_device_name, &dlen) == ESP_OK && dlen > 0) {
            ESP_LOGI("HS_MAIN", "device name from NVS: %s", s_device_name);
        }
        nvs_close(h);
    }
    if (s_device_name[0] == '\0') {
        uint8_t mac[6] = {0};
        esp_read_mac(mac, ESP_MAC_WIFI_STA);
        snprintf(s_device_name, sizeof(s_device_name), "HomeSense-%02X%02X", mac[4], mac[5]);
        ESP_LOGI("HS_MAIN", "device name defaulted by MAC: %s", s_device_name);
    }
}

static inline uint32_t fast_isqrt(uint32_t val)
{
    uint32_t res = 0;
    uint32_t bit = 1u << 14;
    while (bit > val) bit >>= 2;
    while (bit != 0) {
        if (val >= res + bit) {
            val -= res + bit;
            res = (res >> 1) + bit;
        } else {
            res >>= 1;
        }
        bit >>= 2;
    }
    return res;
}

static void csi_rx_cb(void *ctx, wifi_csi_info_t *info)
{
    if (!info || !info->buf || info->len < 4) return;
    int nsc = info->len / 2;
    if (nsc > CSI_MAX_SC) nsc = CSI_MAX_SC;
    const int8_t *b = (const int8_t *)info->buf;

    if (!s_ema_ready) {
        for (int i = 0; i < nsc; i++) {
            int32_t im = b[2 * i], re = b[2 * i + 1];
            s_ema_amp[i] = (float)fast_isqrt((uint32_t)(im * im + re * re));
        }
        s_ema_ready = true;
        s_noise_floor = 0.8f;
        return;
    }

    float diff_sum = 0;
    for (int i = 0; i < nsc; i++) {
        int32_t im = b[2 * i], re = b[2 * i + 1];
        float amp = (float)fast_isqrt((uint32_t)(im * im + re * re));
        float d = amp - s_ema_amp[i];
        if (d < 0) d = -d;
        diff_sum += d;
        // 0.015f EMA rate preserves human motion signature across frames
        s_ema_amp[i] += 0.015f * (amp - s_ema_amp[i]);
    }
    float diff = diff_sum / nsc;
    s_motion_raw = diff;

    // Asymmetric noise floor tracking: drop quickly when quiet, rise very slowly during motion
    if (diff < s_noise_floor) {
        s_noise_floor += 0.01f * (diff - s_noise_floor);
    } else {
        s_noise_floor += 0.0005f * (diff - s_noise_floor);
    }

    // Adaptive threshold sensitive to indoor human motion (walking/gesturing) without touching sensor
    float thr = s_noise_floor + 0.45f;
    float adaptive_ratio = s_noise_floor * 1.40f;
    if (adaptive_ratio > thr) thr = adaptive_ratio;
    if (thr < 1.25f) thr = 1.25f;

    if (diff > thr) {
        if (s_motion_hits < 255) s_motion_hits++;
        if (s_motion_hits >= 2) {
            s_last_motion_us = esp_timer_get_time();
        }
    } else {
        s_motion_hits = 0;
    }

    s_rssi = info->rx_ctrl.rssi;
    s_csi_count++;
}

static void wifi_event_handler(void *arg, esp_event_base_t base, int32_t id, void *data)
{
    if (base == WIFI_EVENT && id == WIFI_EVENT_STA_START) {
        esp_wifi_connect();
    } else if (base == WIFI_EVENT && id == WIFI_EVENT_STA_DISCONNECTED) {
        esp_wifi_set_csi(false);
        s_ema_ready = false;
        wifi_event_sta_disconnected_t *disconn = (wifi_event_sta_disconnected_t *)data;
        ESP_LOGW(TAG, "wifi disconnected (reason=%d), retrying", disconn ? disconn->reason : -1);
        g_state.wifi_ok = false;
        hs_ble_adv_start();
        esp_wifi_connect();
    } else if (base == IP_EVENT && id == IP_EVENT_STA_GOT_IP) {
        ip_event_got_ip_t *e = (ip_event_got_ip_t *)data;
        snprintf(g_state.ip, sizeof(g_state.ip), IPSTR, IP2STR(&e->ip_info.ip));
        g_state.wifi_ok = true;
        xEventGroupSetBits(s_wifi_eg, WIFI_CONNECTED_BIT);
        ESP_LOGI(TAG, "wifi connected ip=%s", g_state.ip);
        hs_ble_adv_stop();
        esp_wifi_set_csi(true);
        ESP_LOGI(TAG, "csi sensing active");
    }
}

static void wifi_init(void)
{
    s_wifi_eg = xEventGroupCreate();
    ESP_ERROR_CHECK(esp_netif_init());
    ESP_ERROR_CHECK(esp_event_loop_create_default());
    esp_netif_create_default_wifi_sta();
    wifi_init_config_t cfg = WIFI_INIT_CONFIG_DEFAULT();
    ESP_ERROR_CHECK(esp_wifi_init(&cfg));
    ESP_ERROR_CHECK(esp_event_handler_instance_register(WIFI_EVENT, ESP_EVENT_ANY_ID, wifi_event_handler, NULL, NULL));
    ESP_ERROR_CHECK(esp_event_handler_instance_register(IP_EVENT, IP_EVENT_STA_GOT_IP, wifi_event_handler, NULL, NULL));

    wifi_config_t wc = {0};
    nvs_handle_t h;
    char nvs_ssid[33] = {0};
    char nvs_pass[65] = {0};
    size_t s_len = sizeof(nvs_ssid);
    size_t p_len = sizeof(nvs_pass);
    if (nvs_open("hs", NVS_READONLY, &h) == ESP_OK) {
        if (nvs_get_str(h, "wifi_ssid", nvs_ssid, &s_len) == ESP_OK && strlen(nvs_ssid) > 0) {
            strlcpy((char *)wc.sta.ssid, nvs_ssid, sizeof(wc.sta.ssid));
            if (nvs_get_str(h, "wifi_pass", nvs_pass, &p_len) == ESP_OK) {
                strlcpy((char *)wc.sta.password, nvs_pass, sizeof(wc.sta.password));
            }
        }
        nvs_close(h);
    }
    if (wc.sta.ssid[0] == 0) {
        strlcpy((char *)wc.sta.ssid, CONFIG_HOMESENSE_WIFI_SSID, sizeof(wc.sta.ssid));
        strlcpy((char *)wc.sta.password, CONFIG_HOMESENSE_WIFI_PASSWORD, sizeof(wc.sta.password));
    }
    wc.sta.threshold.authmode = (wc.sta.password[0] != '\0') ? WIFI_AUTH_WPA2_PSK : WIFI_AUTH_OPEN;
    wc.sta.pmf_cfg.capable = true;
    wc.sta.pmf_cfg.required = false;
    wc.sta.sae_pwe_h2e = WPA3_SAE_PWE_BOTH;

    ESP_ERROR_CHECK(esp_wifi_set_mode(WIFI_MODE_STA));
    ESP_ERROR_CHECK(esp_wifi_set_config(WIFI_IF_STA, &wc));
    ESP_ERROR_CHECK(esp_wifi_set_ps(WIFI_PS_NONE));
    ESP_ERROR_CHECK(esp_wifi_start());
    esp_wifi_set_max_tx_power(56);

    ESP_ERROR_CHECK(esp_wifi_set_csi_rx_cb(csi_rx_cb, NULL));
    wifi_csi_config_t csi_cfg = {
        .lltf_en = true,
        .htltf_en = true,
        .stbc_htltf2_en = true,
        .ltf_merge_en = true,
        .channel_filter_en = false,
        .manu_scale = false,
        .shift = false,
    };
    ESP_ERROR_CHECK(esp_wifi_set_csi_config(&csi_cfg));
    ESP_LOGI(TAG, "station configured for %s (auth: %s)", (char *)wc.sta.ssid, (wc.sta.password[0] != '\0') ? "WPA2" : "OPEN");
}

static void ping_task(void *arg)
{
    int sock = -1;
    struct sockaddr_in dst = {0};
    dst.sin_family = AF_INET;
    dst.sin_port = htons(CONFIG_HOMESENSE_PING_PORT);
    const char payload[16] = "homesense-ping";

    while (1) {
        if (xEventGroupGetBits(s_wifi_eg) & WIFI_CONNECTED_BIT) {
            inet_pton(AF_INET, s_server_ip, &dst.sin_addr);
            if (sock < 0) {
                sock = socket(AF_INET, SOCK_DGRAM, IPPROTO_UDP);
            }
            if (sock >= 0) {
                if (sendto(sock, payload, sizeof(payload), 0, (struct sockaddr *)&dst, sizeof(dst)) < 0) {
                    close(sock);
                    sock = -1;
                }
            }
        } else if (sock >= 0) {
            close(sock);
            sock = -1;
        }
        vTaskDelay(pdMS_TO_TICKS(40));
    }
}

void hs_state_json(char *out, size_t n)
{
    xSemaphoreTake(g_state_mutex, portMAX_DELAY);

    cJSON *r = cJSON_CreateObject();
    cJSON_AddStringToObject(r, "type", "state");
    cJSON_AddStringToObject(r, "device", hs_get_device_name());
    cJSON_AddBoolToObject(r, "present", g_state.present);
    cJSON_AddNumberToObject(r, "confidence", g_state.confidence);
    if (g_state.person[0]) {
        cJSON_AddStringToObject(r, "person", g_state.person);
    } else {
        cJSON_AddNullToObject(r, "person");
    }
    cJSON_AddNumberToObject(r, "person_conf", g_state.person_conf);

    cJSON *radar = cJSON_CreateObject();
    cJSON_AddBoolToObject(radar, "ok", g_state.radar_ok);
    cJSON_AddNumberToObject(radar, "state", g_state.radar_state);
    cJSON_AddNumberToObject(radar, "mov_cm", g_state.radar_mov_cm);
    cJSON_AddNumberToObject(radar, "stat_cm", g_state.radar_stat_cm);
    cJSON_AddNumberToObject(radar, "det_cm", g_state.radar_det_cm);
    cJSON_AddNumberToObject(radar, "mov_e", g_state.radar_mov_e);
    cJSON_AddNumberToObject(radar, "stat_e", g_state.radar_stat_e);
    cJSON_AddItemToObject(r, "radar", radar);

    cJSON *csi = cJSON_CreateObject();
    cJSON_AddNumberToObject(csi, "motion", g_state.csi_motion);
    cJSON_AddBoolToObject(csi, "present", g_state.csi_present);
    cJSON_AddNumberToObject(csi, "rssi", g_state.csi_rssi);
    cJSON_AddNumberToObject(csi, "pps", g_state.csi_pps);
    cJSON_AddItemToObject(r, "csi", csi);

    cJSON *wifi = cJSON_CreateObject();
    cJSON_AddBoolToObject(wifi, "ok", g_state.wifi_ok);
    cJSON_AddStringToObject(wifi, "ip", g_state.ip);
    cJSON_AddItemToObject(r, "wifi", wifi);

    cJSON_AddBoolToObject(r, "blinking", g_state.blinking);
    cJSON_AddNumberToObject(r, "uptime", (double)(esp_timer_get_time() / 1000000));

    xSemaphoreGive(g_state_mutex);

    char *s = cJSON_PrintUnformatted(r);
    if (s) {
        strlcpy(out, s, n);
        cJSON_free(s);
    }
    cJSON_Delete(r);
}

void hs_state_save_identity(void)
{
    nvs_handle_t h;
    if (nvs_open("hs", NVS_READWRITE, &h) != ESP_OK) return;
    xSemaphoreTake(g_state_mutex, portMAX_DELAY);
    nvs_set_str(h, "person", g_state.person);
    nvs_set_blob(h, "pconf", &g_state.person_conf, sizeof(float));
    xSemaphoreGive(g_state_mutex);
    nvs_commit(h);
    nvs_close(h);
}

void hs_state_load_identity(void)
{
    nvs_handle_t h;
    if (nvs_open("hs", NVS_READONLY, &h) != ESP_OK) return;
    size_t len = sizeof(g_state.person);
    if (nvs_get_str(h, "person", g_state.person, &len) != ESP_OK) {
        g_state.person[0] = 0;
    }
    size_t bl = sizeof(float);
    nvs_get_blob(h, "pconf", &g_state.person_conf, &bl);
    nvs_close(h);
}

static void send_state_udp(void)
{
    if (!(xEventGroupGetBits(s_wifi_eg) & WIFI_CONNECTED_BIT)) return;

    static int sock = -1;
    if (sock < 0) {
        sock = socket(AF_INET, SOCK_DGRAM, IPPROTO_UDP);
        if (sock < 0) return;
    }
    char buf[600];
    hs_state_json(buf, sizeof(buf));
    struct sockaddr_in dst = {0};
    dst.sin_family = AF_INET;
    dst.sin_port = htons(CONFIG_HOMESENSE_STATE_PORT);
    inet_pton(AF_INET, s_server_ip, &dst.sin_addr);
    int sent = sendto(sock, buf, strlen(buf), 0, (struct sockaddr *)&dst, sizeof(dst));
    if (sent < 0) {
        close(sock);
        sock = -1;
    } else {
        ESP_LOGI(TAG, "state sent (%d B) -> %s", sent, s_server_ip);
    }
}

static void fusion_task(void *arg)
{
    int64_t last_true_us = 0;
    int64_t last_report_us = 0;
    int64_t last_pps_us = esp_timer_get_time();
    uint32_t last_count = 0;
    bool force_send = true;

    while (1) {
        vTaskDelay(pdMS_TO_TICKS(50));
        int64_t now = esp_timer_get_time();

        if (now - last_pps_us >= 1000000) {
            s_csi_pps = s_csi_count - last_count;
            last_count = s_csi_count;
            last_pps_us = now;
        }

        bool entered = false, exited = false;
        xSemaphoreTake(g_state_mutex, portMAX_DELAY);
        g_state.radar_ok = (now - g_state.radar_last_us) < (int64_t)CONFIG_HOMESENSE_RADAR_TIMEOUT_MS * 1000;
        bool radar_present = g_state.radar_ok && g_state.radar_state != 0;

        int64_t hold_us = g_state.radar_ok
            ? (int64_t)CONFIG_HOMESENSE_CSI_HOLD_S * 1000000
            : 3LL * 1000000; // 3s hold in standalone CSI mode
        int64_t exit_dwell_us = g_state.radar_ok
            ? (int64_t)CONFIG_HOMESENSE_EXIT_DWELL_S * 1000000
            : 2LL * 1000000;  // 2s dwell in standalone CSI mode

        bool csi_act = (s_last_motion_us > 0) && ((now - s_last_motion_us) < hold_us);
        bool any = radar_present || csi_act;

        g_state.csi_motion = s_motion_raw;
        g_state.csi_present = csi_act;
        g_state.csi_rssi = s_rssi;
        g_state.csi_pps = s_csi_pps;
        g_state.wifi_ok = (xEventGroupGetBits(s_wifi_eg) & WIFI_CONNECTED_BIT) != 0;

        if (any) {
            last_true_us = now;
            if (!g_state.present) {
                g_state.present = true;
                entered = true;
            }
        } else if (g_state.present &&
                   (now - last_true_us) > exit_dwell_us) {
            g_state.present = false;
            exited = true;
        }

        if (g_state.present) {
            g_state.confidence = (radar_present && csi_act) ? 0.98f : (radar_present ? 0.90f : 0.60f);
        } else {
            g_state.confidence = 0.0f;
        }
        xSemaphoreGive(g_state_mutex);

        if (entered) {
            ESP_LOGI(TAG, "ENTER room (%s)", radar_present ? "radar" : "csi");
            force_send = true;
        }
        if (exited) {
            ESP_LOGI(TAG, "EXIT room");
            force_send = true;
        }

        if (force_send || (now - last_report_us) >= 200000) {
            force_send = false;
            last_report_us = now;
            send_state_udp();
            hs_ble_notify_state();
        }
    }
}

const char *hs_get_server_ip(void)
{
    return s_server_ip;
}

void hs_apply_config(const char *new_ssid, const char *new_pass, const char *new_srv, const char *new_dev)
{
    nvs_handle_t h;
    if (nvs_open("hs", NVS_READWRITE, &h) == ESP_OK) {
        if (new_ssid && new_ssid[0]) {
            nvs_set_str(h, "wifi_ssid", new_ssid);
        }
        if (new_pass) {
            nvs_set_str(h, "wifi_pass", new_pass);
        }
        if (new_srv && new_srv[0]) {
            nvs_set_str(h, "srv_ip", new_srv);
        }
        if (new_dev && new_dev[0]) {
            nvs_set_str(h, "dev_name", new_dev);
        }
        nvs_commit(h);
        nvs_close(h);
    }

    if (new_dev && new_dev[0]) {
        strlcpy(s_device_name, new_dev, sizeof(s_device_name));
        ESP_LOGI(TAG, "Device name updated -> %s", s_device_name);
    }

    if (new_srv && new_srv[0]) {
        strlcpy(s_server_ip, new_srv, sizeof(s_server_ip));
        ESP_LOGI(TAG, "Server IP updated -> %s", s_server_ip);
    }

    if (new_ssid && new_ssid[0]) {
        ESP_LOGI(TAG, "WiFi config updated -> %s. Reconnecting...", new_ssid);
        wifi_config_t new_wc = {0};
        strlcpy((char *)new_wc.sta.ssid, new_ssid, sizeof(new_wc.sta.ssid));
        if (new_pass) {
            strlcpy((char *)new_wc.sta.password, new_pass, sizeof(new_wc.sta.password));
        }
        new_wc.sta.threshold.authmode = (new_pass && strlen(new_pass) > 0) ? WIFI_AUTH_WPA2_PSK : WIFI_AUTH_OPEN;
        new_wc.sta.pmf_cfg.capable = true;
        new_wc.sta.pmf_cfg.required = false;
        new_wc.sta.sae_pwe_h2e = WPA3_SAE_PWE_BOTH;

        esp_wifi_disconnect();
        esp_wifi_stop();
        vTaskDelay(pdMS_TO_TICKS(100));
        esp_wifi_set_config(WIFI_IF_STA, &new_wc);
        esp_wifi_start();
        esp_wifi_connect();
    }
}

#define BLINK_GPIO_1 8
#define BLINK_GPIO_2 2
#define BLINK_GPIO_3 3

static volatile int64_t s_blink_until_us = 0;

static void blink_task(void *arg)
{
    gpio_reset_pin(BLINK_GPIO_1);
    gpio_set_direction(BLINK_GPIO_1, GPIO_MODE_OUTPUT);
    gpio_reset_pin(BLINK_GPIO_2);
    gpio_set_direction(BLINK_GPIO_2, GPIO_MODE_OUTPUT);
    gpio_reset_pin(BLINK_GPIO_3);
    gpio_set_direction(BLINK_GPIO_3, GPIO_MODE_OUTPUT);

    while (1) {
        int64_t now = esp_timer_get_time();
        if (now < s_blink_until_us) {
            xSemaphoreTake(g_state_mutex, portMAX_DELAY);
            g_state.blinking = true;
            xSemaphoreGive(g_state_mutex);

            gpio_set_level(BLINK_GPIO_1, 0); // SuperMini onboard LED on (active low)
            gpio_set_level(BLINK_GPIO_2, 1);
            gpio_set_level(BLINK_GPIO_3, 1);
            vTaskDelay(pdMS_TO_TICKS(150));

            gpio_set_level(BLINK_GPIO_1, 1); // off
            gpio_set_level(BLINK_GPIO_2, 0);
            gpio_set_level(BLINK_GPIO_3, 0);
            vTaskDelay(pdMS_TO_TICKS(150));
        } else {
            if (g_state.blinking) {
                xSemaphoreTake(g_state_mutex, portMAX_DELAY);
                g_state.blinking = false;
                xSemaphoreGive(g_state_mutex);
            }
            gpio_set_level(BLINK_GPIO_1, 1);
            gpio_set_level(BLINK_GPIO_2, 0);
            gpio_set_level(BLINK_GPIO_3, 0);
            vTaskDelay(pdMS_TO_TICKS(100));
        }
    }
}

static void ota_task(void *arg)
{
    char *url = (char *)arg;
    ESP_LOGI(TAG, "Starting OTA update from: %s", url);
    esp_http_client_config_t http_cfg = {
        .url = url,
        .timeout_ms = 20000,
        .keep_alive_enable = true,
    };
    esp_https_ota_config_t ota_cfg = {
        .http_config = &http_cfg,
    };
    esp_err_t ret = esp_https_ota(&ota_cfg);
    if (ret == ESP_OK) {
        ESP_LOGI(TAG, "OTA succeeded! Rebooting into new firmware...");
        vTaskDelay(pdMS_TO_TICKS(1000));
        esp_restart();
    } else {
        ESP_LOGE(TAG, "OTA failed: %s", esp_err_to_name(ret));
    }
    free(url);
    vTaskDelete(NULL);
}

static void identity_task(void *arg)
{
    int sock = socket(AF_INET, SOCK_DGRAM, IPPROTO_UDP);
    struct sockaddr_in addr = {0};
    addr.sin_family = AF_INET;
    addr.sin_addr.s_addr = htonl(INADDR_ANY);
    addr.sin_port = htons(CONFIG_HOMESENSE_ESP_PORT);
    if (bind(sock, (struct sockaddr *)&addr, sizeof(addr)) < 0) {
        ESP_LOGE(TAG, "identity bind failed");
        vTaskDelete(NULL);
    }

    char buf[512];
    while (1) {
        int n = recv(sock, buf, sizeof(buf) - 1, 0);
        if (n <= 0) continue;
        buf[n] = 0;
        cJSON *r = cJSON_Parse(buf);
        if (!r) continue;

        cJSON *cmd = cJSON_GetObjectItem(r, "cmd");
        if (cmd && cJSON_IsString(cmd) && strcmp(cmd->valuestring, "blink") == 0) {
            int duration_s = 20;
            cJSON *dur = cJSON_GetObjectItem(r, "duration");
            if (dur && cJSON_IsNumber(dur)) duration_s = dur->valueint;
            s_blink_until_us = esp_timer_get_time() + (int64_t)duration_s * 1000000LL;
            ESP_LOGI(TAG, "LED blink requested for %d seconds", duration_s);
            cJSON_Delete(r);
            continue;
        }

        if (cmd && cJSON_IsString(cmd) && strcmp(cmd->valuestring, "ota") == 0) {
            cJSON *u = cJSON_GetObjectItem(r, "url");
            if (u && cJSON_IsString(u) && u->valuestring[0]) {
                char *url_copy = strdup(u->valuestring);
                if (url_copy) {
                    xTaskCreate(ota_task, "hs_ota", 8192, url_copy, 5, NULL);
                }
            }
            cJSON_Delete(r);
            continue;
        }

        if (cmd && cJSON_IsString(cmd) && strcmp(cmd->valuestring, "wifi_set") == 0) {
            cJSON *s = cJSON_GetObjectItem(r, "ssid");
            cJSON *p = cJSON_GetObjectItem(r, "password");
            cJSON *srv = cJSON_GetObjectItem(r, "server_ip");
            cJSON *d = cJSON_GetObjectItem(r, "device");
            if (!d) d = cJSON_GetObjectItem(r, "dev_name");
            const char *new_ssid = (s && cJSON_IsString(s)) ? s->valuestring : NULL;
            const char *new_pass = (p && cJSON_IsString(p)) ? p->valuestring : "";
            const char *new_srv = (srv && cJSON_IsString(srv)) ? srv->valuestring : NULL;
            const char *new_dev = (d && cJSON_IsString(d)) ? d->valuestring : NULL;
            hs_apply_config(new_ssid, new_pass, new_srv, new_dev);
            cJSON_Delete(r);
            continue;
        }

        cJSON *p = cJSON_GetObjectItem(r, "person");
        cJSON *pc = cJSON_GetObjectItem(r, "person_conf");
        xSemaphoreTake(g_state_mutex, portMAX_DELAY);
        if (cJSON_IsString(p)) {
            strlcpy(g_state.person, p->valuestring, sizeof(g_state.person));
        } else if (cJSON_IsNull(p)) {
            g_state.person[0] = 0;
            g_state.person_conf = 0;
        }
        if (cJSON_IsNumber(pc)) {
            g_state.person_conf = (float)pc->valuedouble;
        }
        xSemaphoreGive(g_state_mutex);
        cJSON_Delete(r);
        hs_state_save_identity();
        hs_ble_notify_state();
        ESP_LOGI(TAG, "identity updated: %s", g_state.person[0] ? g_state.person : "(none)");
    }
}

static void usb_cmd_task(void *arg)
{
    char line[256];
    int pos = 0;
    while (1) {
        int c = fgetc(stdin);
        if (c == EOF) {
            vTaskDelay(pdMS_TO_TICKS(50));
            continue;
        }
        if (c == '\r' || c == '\n') {
            if (pos > 0) {
                line[pos] = 0;
                cJSON *r = cJSON_Parse(line);
                if (r) {
                    cJSON *s = cJSON_GetObjectItem(r, "ssid");
                    cJSON *p = cJSON_GetObjectItem(r, "password");
                    cJSON *srv = cJSON_GetObjectItem(r, "server_ip");
                    cJSON *d = cJSON_GetObjectItem(r, "device");
                    if (!d) d = cJSON_GetObjectItem(r, "dev_name");
                    const char *new_ssid = (s && cJSON_IsString(s)) ? s->valuestring : NULL;
                    const char *new_pass = (p && cJSON_IsString(p)) ? p->valuestring : "";
                    const char *new_srv = (srv && cJSON_IsString(srv)) ? srv->valuestring : NULL;
                    const char *new_dev = (d && cJSON_IsString(d)) ? d->valuestring : NULL;
                    hs_apply_config(new_ssid, new_pass, new_srv, new_dev);
                    cJSON_Delete(r);
                    printf("{\"ok\":true,\"msg\":\"usb config applied\"}\n");
                    fflush(stdout);
                }
                pos = 0;
            }
        } else if (pos < (int)sizeof(line) - 1) {
            line[pos++] = (char)c;
        }
    }
}

void app_main(void)
{
    esp_err_t err = nvs_flash_init();
    if (err == ESP_ERR_NVS_NO_FREE_PAGES || err == ESP_ERR_NVS_NEW_VERSION_FOUND) {
        ESP_ERROR_CHECK(nvs_flash_erase());
        ESP_ERROR_CHECK(nvs_flash_init());
    }

    g_state_mutex = xSemaphoreCreateMutex();
    memset(&g_state, 0, sizeof(g_state));
    strlcpy(g_state.ip, "0.0.0.0", sizeof(g_state.ip));
    hs_state_load_identity();
    load_config_from_nvs();

    ESP_LOGI(TAG, "HomeSense node %s (fw %s)", hs_get_device_name(), HS_FW_VERSION);

    ble_gatt_start();
    wifi_init();
    ld2410b_start();

    xTaskCreate(ping_task, "hs_ping", 3072, NULL, 4, NULL);
    xTaskCreate(identity_task, "hs_ident", 4096, NULL, 5, NULL);
    xTaskCreate(fusion_task, "hs_fusion", 4608, NULL, 4, NULL);
    xTaskCreate(usb_cmd_task, "hs_usb", 4096, NULL, 3, NULL);
    xTaskCreate(blink_task, "hs_blink", 2048, NULL, 2, NULL);
}
