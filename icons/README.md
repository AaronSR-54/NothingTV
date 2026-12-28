# Iconos de NothingTV

[Simple Icons](https://github.com/simple-icons/simple-icons) 16.42.0 aporta Netflix, Google Play, Jellyfin, LocalSend, Stremio, Twitch, YouTube y YouTube Music. Prime Video usa en tiempo de ejecución el icono que Android obtiene de la app instalada; no se redistribuye aquí una copia de su icono de Google Play. Las marcas pertenecen a sus titulares y su uso puede estar sujeto a condiciones adicionales. TizenTube usa el mismo icono que YouTube. Los otros siete pictogramas son dibujos propios para este launcher.

El APK incluye las siluetas generadas a partir de estos SVG. NothingTV busca primero un dibujo personalizado, luego una silueta incluida y después el icono monocromo o la capa frontal que ofrece Android. Para las demás apps, intenta extraer la figura del icono instalado. Si no puede separarla del fondo, muestra la inicial de la app. Todo funciona sin conexión. El modo Original usa el icono a color instalado.

Para añadir tus propios iconos, genera o coloca PNG con el nombre `<paquete>.png` en la carpeta `Android/data/com.aaronsr.nothingtv/files/icons/` de la TV y vuelve a iniciar NothingTV. `./icons/render.sh` conserva la opción de generar PNG en `out/icons` para uso local.
