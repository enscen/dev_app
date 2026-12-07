#include "ble_gatt.h"
#include <stdio.h>
#include <string.h>
#include "esp_log.h"
#include "esp_bt.h"
#include "esp_bt_main.h"
#include "esp_timer.h"
#include "esp_gap_ble_api.h"
#include "esp_gatts_api.h"
#include "esp_gatt_common_api.h"
#include "sdkconfig.h"
#include "app_state.h"
#include "cJSON.h"

#define TAG "HS_BLE"
#define HS_APP_ID 0x55
#define HS_SVC_UUID 0xABF0
#define HS_CHAR_STATE_UUID 0xABF1
#define HS_CHAR_INFO_UUID 0xABF2
#define HS_CHAR_CFG_UUID 0xABF3

enum {
    IDX_SVC,
    IDX_CHAR_STATE_DECL,
    IDX_CHAR_STATE_VAL,
    IDX_CHAR_STATE_CCCD,
    IDX_CHAR_INFO_DECL,
    IDX_CHAR_INFO_VAL,
    IDX_CHAR_CFG_DECL,
    IDX_CHAR_CFG_VAL,
    HS_IDX_NB,
};

static uint16_t s_handles[HS_IDX_NB];
static esp_gatt_if_t s_gatts_if = ESP_GATT_IF_NONE;
static bool s_connected = false;
static uint16_t s_conn_id = 0;
static bool s_notify_enabled = false;

static uint16_t s_prim_uuid = ESP_GATT_UUID_PRI_SERVICE;
static uint16_t s_chardecl_uuid = ESP_GATT_UUID_CHAR_DECLARE;
static uint16_t s_svc_uuid = HS_SVC_UUID;
static uint16_t s_state_uuid = HS_CHAR_STATE_UUID;
static uint16_t s_info_uuid = HS_CHAR_INFO_UUID;
static uint16_t s_cfg_uuid = HS_CHAR_CFG_UUID;
static uint16_t s_cccd_uuid = ESP_GATT_UUID_CHAR_CLIENT_CONFIG;

static uint8_t s_prop_read_notify = ESP_GATT_CHAR_PROP_BIT_READ | ESP_GATT_CHAR_PROP_BIT_NOTIFY;
static uint8_t s_prop_read = ESP_GATT_CHAR_PROP_BIT_READ;
static uint8_t s_prop_read_write = ESP_GATT_CHAR_PROP_BIT_READ | ESP_GATT_CHAR_PROP_BIT_WRITE;

static uint8_t s_state_val[2] = {0x7B, 0x7D};
static uint8_t s_info_val[2] = {0x7B, 0x7D};
static uint8_t s_cfg_val[2] = {0x7B, 0x7D};
static uint16_t s_cccd_val = 0;

static const esp_gatts_attr_db_t s_gatt_db[HS_IDX_NB] = {
    [IDX_SVC] = {{ESP_GATT_AUTO_RSP},
                 {ESP_UUID_LEN_16, (uint8_t *)&s_prim_uuid, ESP_GATT_PERM_READ, 2, 2, (uint8_t *)&s_svc_uuid}},
    [IDX_CHAR_STATE_DECL] = {{ESP_GATT_AUTO_RSP},
                             {ESP_UUID_LEN_16, (uint8_t *)&s_chardecl_uuid, ESP_GATT_PERM_READ, 1, 1, &s_prop_read_notify}},
    [IDX_CHAR_STATE_VAL] = {{0},
                            {ESP_UUID_LEN_16, (uint8_t *)&s_state_uuid, ESP_GATT_PERM_READ, 512, 2, s_state_val}},
    [IDX_CHAR_STATE_CCCD] = {{ESP_GATT_AUTO_RSP},
                             {ESP_UUID_LEN_16, (uint8_t *)&s_cccd_uuid, ESP_GATT_PERM_READ | ESP_GATT_PERM_WRITE, 2, 2, (uint8_t *)&s_cccd_val}},
    [IDX_CHAR_INFO_DECL] = {{ESP_GATT_AUTO_RSP},
                            {ESP_UUID_LEN_16, (uint8_t *)&s_chardecl_uuid, ESP_GATT_PERM_READ, 1, 1, &s_prop_read}},
    [IDX_CHAR_INFO_VAL] = {{0},
                           {ESP_UUID_LEN_16, (uint8_t *)&s_info_uuid, ESP_GATT_PERM_READ, 256, 2, s_info_val}},
    [IDX_CHAR_CFG_DECL] = {{ESP_GATT_AUTO_RSP},
                           {ESP_UUID_LEN_16, (uint8_t *)&s_chardecl_uuid, ESP_GATT_PERM_READ, 1, 1, &s_prop_read_write}},
    [IDX_CHAR_CFG_VAL] = {{0},
                          {ESP_UUID_LEN_16, (uint8_t *)&s_cfg_uuid, ESP_GATT_PERM_READ | ESP_GATT_PERM_WRITE, 256, 2, s_cfg_val}},
};

static uint8_t s_adv_data[] = {
    0x02, 0x01, 0x06,
    0x03, 0x03, 0xF0, 0xAB,
};
static uint8_t s_scan_rsp[31];

static esp_ble_adv_params_t s_adv_params = {
    .adv_int_min = 0x200,
    .adv_int_max = 0x300,
    .adv_type = ADV_TYPE_IND,
    .own_addr_type = BLE_ADDR_TYPE_PUBLIC,
    .channel_map = ADV_CHNL_ALL,
    .adv_filter_policy = ADV_FILTER_ALLOW_SCAN_ANY_CON_ANY,
};

static void build_scan_rsp(void)
{
    const char *name = hs_get_device_name();
    size_t n = strlen(name);
    if (n > 29) n = 29;
    s_scan_rsp[0] = (uint8_t)(n + 1);
    s_scan_rsp[1] = 0x09;
    memcpy(&s_scan_rsp[2], name, n);
}

static void gap_cb(esp_gap_ble_cb_event_t event, esp_ble_gap_cb_param_t *param)
{
    switch (event) {
    case ESP_GAP_BLE_ADV_DATA_RAW_SET_COMPLETE_EVT:
        esp_ble_gap_config_scan_rsp_data_raw(s_scan_rsp, s_scan_rsp[0] + 1);
        break;
    case ESP_GAP_BLE_SCAN_RSP_DATA_RAW_SET_COMPLETE_EVT:
        esp_ble_gap_start_advertising(&s_adv_params);
        break;
    default:
        break;
    }
}

void hs_ble_notify_state(void)
{
    if (!s_connected || !s_notify_enabled) return;
    char buf[512];
    hs_state_json(buf, sizeof(buf));
    esp_ble_gatts_send_indicate(s_gatts_if, s_conn_id, s_handles[IDX_CHAR_STATE_VAL],
                                (uint16_t)strlen(buf), (uint8_t *)buf, false);
}

static void handle_read(esp_gatt_if_t gatts_if, esp_ble_gatts_cb_param_t *param)
{
    char buf[512];
    uint16_t handle = param->read.handle;

    if (handle == s_handles[IDX_CHAR_STATE_VAL]) {
        hs_state_json(buf, sizeof(buf));
    } else if (handle == s_handles[IDX_CHAR_INFO_VAL]) {
        snprintf(buf, sizeof(buf),
                 "{\"device\":\"%s\",\"fw\":\"%s\",\"ip\":\"%s\",\"uptime\":%lld}",
                 hs_get_device_name(), HS_FW_VERSION, g_state.ip,
                 (long long)(esp_timer_get_time() / 1000000));
    } else if (handle == s_handles[IDX_CHAR_CFG_VAL]) {
        snprintf(buf, sizeof(buf), "{\"server_ip\":\"%s\"}", hs_get_server_ip());
    } else {
        esp_ble_gatts_send_response(gatts_if, param->read.conn_id, param->read.trans_id,
                                    ESP_GATT_READ_NOT_PERMIT, NULL);
        return;
    }

    esp_gatt_rsp_t rsp = {0};
    rsp.attr_value.handle = handle;
    rsp.attr_value.len = (uint16_t)strlen(buf);
    if (rsp.attr_value.len > sizeof(rsp.attr_value.value)) {
        rsp.attr_value.len = sizeof(rsp.attr_value.value);
    }
    memcpy(rsp.attr_value.value, buf, rsp.attr_value.len);
    esp_ble_gatts_send_response(gatts_if, param->read.conn_id, param->read.trans_id, ESP_GATT_OK, &rsp);
}

static void gatts_event_handler(esp_gatts_cb_event_t event, esp_gatt_if_t gatts_if, esp_ble_gatts_cb_param_t *param)
{
    switch (event) {
    case ESP_GATTS_REG_EVT:
        if (param->reg.status != ESP_GATT_OK) {
            ESP_LOGE(TAG, "reg failed %d", param->reg.status);
            break;
        }
        s_gatts_if = gatts_if;
        esp_ble_gap_set_device_name(hs_get_device_name());
        esp_ble_gap_config_adv_data_raw(s_adv_data, sizeof(s_adv_data));
        esp_ble_gatts_create_attr_tab(s_gatt_db, gatts_if, HS_IDX_NB, HS_APP_ID);
        break;
    case ESP_GATTS_CREATE_EVT:
        if (param->create.status != ESP_GATT_OK) {
            ESP_LOGE(TAG, "create tab failed %d", param->create.status);
            break;
        }
        for (int i = 0; i < HS_IDX_NB; i++) {
            s_handles[i] = param->create.service_handle + i;
        }
        esp_ble_gatts_start_service(s_handles[IDX_SVC]);
        ESP_LOGI(TAG, "service started, state char handle=%d", s_handles[IDX_CHAR_STATE_VAL]);
        break;
    case ESP_GATTS_READ_EVT:
        handle_read(gatts_if, param);
        break;
    case ESP_GATTS_WRITE_EVT:
        if (param->write.handle == s_handles[IDX_CHAR_STATE_CCCD] && param->write.len == 2) {
            s_notify_enabled = (param->write.value[0] & 0x01) != 0;
            ESP_LOGI(TAG, "notify %s", s_notify_enabled ? "enabled" : "disabled");
            if (s_notify_enabled) hs_ble_notify_state();
        } else if (param->write.handle == s_handles[IDX_CHAR_CFG_VAL]) {
            char val[256] = {0};
            int len = param->write.len;
            if (len > sizeof(val) - 1) len = sizeof(val) - 1;
            memcpy(val, param->write.value, len);
            val[len] = '\0';
            ESP_LOGI(TAG, "BLE config write: %s", val);

            cJSON *r = cJSON_Parse(val);
            if (r) {
                cJSON *s = cJSON_GetObjectItem(r, "ssid");
                cJSON *p = cJSON_GetObjectItem(r, "password");
                if (!p) p = cJSON_GetObjectItem(r, "pass");
                cJSON *srv = cJSON_GetObjectItem(r, "server_ip");
                if (!srv) srv = cJSON_GetObjectItem(r, "srv");
                cJSON *d = cJSON_GetObjectItem(r, "device");
                if (!d) d = cJSON_GetObjectItem(r, "dev_name");
                const char *ssid = (s && cJSON_IsString(s)) ? s->valuestring : NULL;
                const char *pass = (p && cJSON_IsString(p)) ? p->valuestring : "";
                const char *srv_ip = (srv && cJSON_IsString(srv)) ? srv->valuestring : NULL;
                const char *dev = (d && cJSON_IsString(d)) ? d->valuestring : NULL;
                hs_apply_config(ssid, pass, srv_ip, dev);
                cJSON_Delete(r);
            }
            if (param->write.need_rsp) {
                esp_ble_gatts_send_response(gatts_if, param->write.conn_id, param->write.trans_id, ESP_GATT_OK, NULL);
            }
        }
        break;
    case ESP_GATTS_CONNECT_EVT:
        s_connected = true;
        s_conn_id = param->connect.conn_id;
        ESP_LOGI(TAG, "client connected");
        break;
    case ESP_GATTS_DISCONNECT_EVT:
        s_connected = false;
        s_notify_enabled = false;
        ESP_LOGI(TAG, "client disconnected");
        esp_ble_gap_start_advertising(&s_adv_params);
        break;
    default:
        break;
    }
}

void hs_ble_adv_start(void)
{
    esp_ble_gap_start_advertising(&s_adv_params);
    ESP_LOGI(TAG, "BLE advertising started");
}

void hs_ble_adv_stop(void)
{
    esp_ble_gap_stop_advertising();
    ESP_LOGI(TAG, "BLE advertising stopped (WiFi active, cooling down)");
}

void ble_gatt_start(void)
{
    build_scan_rsp();
    esp_bt_controller_mem_release(ESP_BT_MODE_CLASSIC_BT);
    esp_bt_controller_config_t bt_cfg = BT_CONTROLLER_INIT_CONFIG_DEFAULT();
    ESP_ERROR_CHECK(esp_bt_controller_init(&bt_cfg));
    ESP_ERROR_CHECK(esp_bt_controller_enable(ESP_BT_MODE_BLE));
    ESP_ERROR_CHECK(esp_bluedroid_init());
    ESP_ERROR_CHECK(esp_bluedroid_enable());
    ESP_ERROR_CHECK(esp_ble_gatts_register_callback(gatts_event_handler));
    ESP_ERROR_CHECK(esp_ble_gap_register_callback(gap_cb));
    ESP_ERROR_CHECK(esp_ble_gatts_app_register(HS_APP_ID));
    ESP_ERROR_CHECK(esp_ble_gatt_set_local_mtu(517));
    ESP_LOGI(TAG, "BLE GATT started as %s", hs_get_device_name());
}
