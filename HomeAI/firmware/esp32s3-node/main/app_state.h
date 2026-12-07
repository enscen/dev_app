#pragma once

#include <stdbool.h>
#include <stdint.h>
#include <stddef.h>
#include "freertos/FreeRTOS.h"
#include "freertos/semphr.h"

typedef struct {
    bool radar_ok;
    int64_t radar_last_us;
    uint8_t radar_state;
    uint16_t radar_mov_cm;
    uint16_t radar_stat_cm;
    uint16_t radar_det_cm;
    uint8_t radar_mov_e;
    uint8_t radar_stat_e;

    float csi_motion;
    bool csi_present;
    int8_t csi_rssi;
    uint32_t csi_pps;

    bool present;
    float confidence;

    char person[32];
    float person_conf;

    bool wifi_ok;
    char ip[16];
    bool blinking;
} hs_state_t;

extern hs_state_t g_state;
extern SemaphoreHandle_t g_state_mutex;
extern const char *HS_FW_VERSION;

void hs_state_json(char *out, size_t out_len);
void hs_state_save_identity(void);
void hs_state_load_identity(void);
void hs_ble_notify_state(void);
void hs_apply_config(const char *ssid, const char *pass, const char *server_ip, const char *device);
const char *hs_get_server_ip(void);
const char *hs_get_device_name(void);
