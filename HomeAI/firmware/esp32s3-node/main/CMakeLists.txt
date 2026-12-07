idf_component_register(
    SRCS "main.c" "ld2410b.c" "ble_gatt.c"
    INCLUDE_DIRS "."
    REQUIRES esp_wifi esp_netif esp_event nvs_flash esp_timer json bt driver esp_https_ota app_update
)
