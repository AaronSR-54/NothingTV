# Iconos de NothingTV

[Simple Icons](https://github.com/simple-icons/simple-icons) 16.42.0 aporta Netflix, Google Play, Jellyfin, LocalSend, Stremio, Twitch, YouTube y YouTube Music. El icono monocromo de Prime Video se ha extraído de su [icono oficial de Google Play](https://play.google.com/store/apps/details?id=com.amazon.amazonvideo.livingroom). Las marcas pertenecen a sus titulares. TizenTube usa el mismo icono que YouTube. Los otros siete pictogramas son dibujos propios para este launcher.

Ejecuta ./icons/render.sh desde el proyecto para generar PNG en out/icons. Con la Thomson conectada, usa `adb -s "$(cat device/serial)" push out/icons/. /sdcard/Android/data/com.aaronsr.punto/files/icons/` y vuelve a iniciar NothingTV. El modo liso conserva mejor los detalles pequeños.
