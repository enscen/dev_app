#include "ld2410b.h"
#include <string.h>
#include "freertos/FreeRTOS.h"
#include "freertos/task.h"
#include "driver/uart.h"
#include "esp_log.h"
#include "esp_timer.h"
#include "sdkconfig.h"
#include "app_state.h"

#define TAG "HS_LD2410"
#define LD_UART UART_NUM_1

typedef enum {
    ST_H0, ST_H1, ST_H2, ST_H3, ST_LEN0, ST_LEN1, ST_DATA
} parse_state_t;

static void parse_task(void *arg)
{
    uint8_t buf[256];
    uint8_t payload[64];
    parse_state_t st = ST_H0;
    uint16_t len = 0;
    uint16_t got = 0;

    while (1) {
        int n = uart_read_bytes(LD_UART, buf, sizeof(buf), pdMS_TO_TICKS(200));
        for (int i = 0; i < n; i++) {
            uint8_t b = buf[i];
            switch (st) {
            case ST_H0:
                if (b == 0xFD) st = ST_H1;
                break;
            case ST_H1:
                if (b == 0xFC) st = ST_H2;
                else if (b != 0xFD) st = ST_H0;
                break;
            case ST_H2:
                if (b == 0xFB) st = ST_H3;
                else if (b == 0xFD) st = ST_H1;
                else st = ST_H0;
                break;
            case ST_H3:
                if (b == 0xFA) st = ST_LEN0;
                else if (b == 0xFD) st = ST_H1;
                else st = ST_H0;
                break;
            case ST_LEN0:
                len = b;
                st = ST_LEN1;
                break;
            case ST_LEN1:
                len |= (uint16_t)b << 8;
                got = 0;
                st = (len >= 11 && len <= sizeof(payload)) ? ST_DATA : ST_H0;
                break;
            case ST_DATA:
                payload[got++] = b;
                if (got >= len) {
                    st = ST_H0;
                    if (payload[0] == 0x02 && payload[1] == 0xAA) {
                        xSemaphoreTake(g_state_mutex, portMAX_DELAY);
                        g_state.radar_ok = true;
                        g_state.radar_state = payload[2];
                        g_state.radar_mov_cm = payload[3] | ((uint16_t)payload[4] << 8);
                        g_state.radar_mov_e = payload[5];
                        g_state.radar_stat_cm = payload[6] | ((uint16_t)payload[7] << 8);
                        g_state.radar_stat_e = payload[8];
                        g_state.radar_det_cm = payload[9] | ((uint16_t)payload[10] << 8);
                        g_state.radar_last_us = esp_timer_get_time();
                        xSemaphoreGive(g_state_mutex);
                    }
                }
                break;
            }
        }
    }
}

void ld2410b_start(void)
{
    uart_config_t cfg = {
        .baud_rate = 256000,
        .data_bits = UART_DATA_8_BITS,
        .parity = UART_PARITY_DISABLE,
        .stop_bits = UART_STOP_BITS_1,
        .flow_ctrl = UART_HW_FLOWCTRL_DISABLE,
        .source_clk = UART_SCLK_DEFAULT,
    };
    ESP_ERROR_CHECK(uart_driver_install(LD_UART, 512, 0, 0, NULL, 0));
    ESP_ERROR_CHECK(uart_param_config(LD_UART, &cfg));
    ESP_ERROR_CHECK(uart_set_pin(LD_UART, CONFIG_HOMESENSE_UART_TX, CONFIG_HOMESENSE_UART_RX,
                                 UART_PIN_NO_CHANGE, UART_PIN_NO_CHANGE));
    xTaskCreate(parse_task, "hs_ld2410", 4096, NULL, 6, NULL);
    ESP_LOGI(TAG, "LD2410B uart1 rx=%d tx=%d @256000", CONFIG_HOMESENSE_UART_RX, CONFIG_HOMESENSE_UART_TX);
}
