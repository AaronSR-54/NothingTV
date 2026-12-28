# Iconos de NothingTV

[Simple Icons](https://github.com/simple-icons/simple-icons) 16.42.0 aporta Netflix, Google Play, Jellyfin, LocalSend, Stremio, Twitch, YouTube y YouTube Music. Prime Video usa en tiempo de ejecución el icono que Android obtiene de la app instalada; no se redistribuye aquí una copia de su icono de Google Play. Las marcas pertenecen a sus titulares y su uso puede estar sujeto a condiciones adicionales. TizenTube usa el mismo icono que YouTube. Los otros siete pictogramas son dibujos propios para este launcher.

Ejecuta ./icons/render.sh desde el proyecto para generar PNG en out/icons. Para cada icono crea una silueta monocroma (`<paquete>.png`, para los modos liso y de puntos); el modo original usa el icono real de cada app. Con la Thomson conectada, usa `adb -s "$(cat device/serial)" push out/icons/. /sdcard/Android/data/com.aaronsr.nothingtv/files/icons/` y vuelve a iniciar NothingTV. El modo liso conserva mejor los detalles pequeños.
