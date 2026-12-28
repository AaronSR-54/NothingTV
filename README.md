# NothingTV

Launcher en Java para Android TV 8 o posterior. El paquete `com.aaronsr.punto` se abre desde Aplicaciones y puede elegirse como inicio del sistema. En televisores que priorizan Google TV, activa «Inicio automático de NothingTV» en Ajustes → Accesibilidad. El servicio abre NothingTV al arrancar y cuando aparece la pantalla de inicio de Google TV. Solo escucha cambios de ventana de Google TV y no solicita acceso al contenido de las ventanas. Para detener la redirección, desactiva el servicio en el mismo menú.

NothingTV es un proyecto independiente; no está afiliado, patrocinado ni aprobado por Nothing Technology Limited, Google, Amazon, Netflix ni los demás titulares de marcas mencionados. Los nombres e iconos de apps se usan para identificarlas. Las marcas y sus derechos siguen perteneciendo a sus titulares.

## Prueba en la Thomson

Pon el ordenador y la TV en la misma red de confianza. En Ajustes → Sistema → Información pulsa siete veces Compilación de Android TV si aún no ves Opciones para desarrolladores. Activa la depuración inalámbrica si está disponible.

- Si hay emparejamiento, elige Vincular dispositivo mediante código y ejecuta `adb pair IP:PUERTO_DE_VINCULACIÓN`. Introduce el código en la terminal. Después usa el puerto de conexión que muestra la pantalla principal de depuración inalámbrica.
- Si el firmware solo ofrece depuración USB o de red, habilítala y comprueba si admite ADB por el puerto 5555. Acepta en la TV el aviso del ordenador que acabas de conectar. El puerto puede estar cerrado en algunos firmwares.

Desde este directorio ejecuta `./tv.sh IP:PUERTO`. Sin argumentos busca por mDNS la TV guardada y reutiliza la última conexión. Para limitarte a comprobar la conexión y clonar las referencias usa `./connect.sh IP:PUERTO`. Ambos repositorios se descargan en references/ sin ejecutar sus instaladores.

El script de prueba exige el modelo Thomson 240G. Instala el APK firmado, comprueba el manejador de Inicio, reinicia solo NothingTV, simula pulsaciones y guarda cinco capturas, tiempos de inicio, gfxinfo y Logcat del UID en device/. No uses el mando durante la prueba. Si se detiene, consulta la última carpeta. Las capturas pueden contener datos personales. No se suben a ningún servicio. Al terminar puedes cerrar la conexión con `adb disconnect IP:PUERTO` y apagar la depuración en la TV.

## Mando

- Izquierda y derecha cambian el foco. Desde favoritos, pulsa Arriba y OK para abrir el panel rápido de Google TV. Si el sistema bloquea el despliegue, se abren los ajustes completos, también disponibles en Opciones. Desde ese botón, Izquierda lleva a Opciones y después al selector de tema (pantalla para sistema, sol para claro y luna para oscuro). Cada pulsación de OK cambia al siguiente tema y solo se muestra el icono activo. Abajo lleva a las entradas disponibles o al reproductor si está activo.
- Pulsa OK para abrir. Mantén OK en un favorito para moverlo y pulsa OK o Atrás para guardar. El último icono de nueve puntos abre Biblioteca. Opciones → Favoritos permite elegir hasta ocho favoritos.
- Mantén OK en una entrada HDMI para darle nombre. Se muestran hasta cuatro entradas físicas detectadas.
- Biblioteca muestra 18 apps por página. Avanza con las flechas. Mantén OK para fijar, quitar, ocultar solo en NothingTV o consultar información. Atrás vuelve. El botón Y de un gamepad abre directamente la biblioteca.
- Menú u Opciones permite elegir iconos lisos, coloridos (el icono real de cada app con su propio fondo), de puntos u originales, cambiar nombre y ciudad, recuperar las apps ocultas o ir a Ajustes de Android. Una ciudad vacía desactiva el clima. Al configurarla se consulta Open-Meteo por HTTPS. La hora sigue el formato del sistema.
- Opciones → Sistema → Actualizaciones consulta la última versión de GitHub Releases. Descarga `NothingTV.apk` y abre el instalador de Android; la primera vez puede pedir permiso para instalar apps desconocidas.
- Con una sesión de Spotify visible, los controles de reproducción aparecen abajo a la derecha. Se puede seguir entrando desde Opciones. El acceso a notificaciones, el administrador para el temporizador aproximado y el salvapantallas son opcionales y no se activan al instalar.
- Atrás desde el inicio sale de NothingTV.

## Desarrollo

Se necesita JDK 21, zip, OpenSSL, plataforma Android 35 y Build Tools 35.0.0. El SDK se busca en ~/android-sdk o en PUNTO_SDK. No hace falta Gradle.

```bash
./test.sh
./build.sh
```

La primera compilación crea la clave local .local.jks y su contraseña .local.pass. Conserva ambas en privado para poder actualizar la instalación. El APK se genera en out/NothingTV.apk. Las imágenes de preview/ son simulaciones Java2D con datos de ejemplo e iniciales. Las pruebas JVM cubren navegación, límites de página y persistencia del orden. No verifican los servicios Android ni el rendimiento de la TV.

Para futuras publicaciones, incrementa `versionCode` y `versionName` en `AndroidManifest.xml`, crea y sube un tag como `v1.2.0`, y ejecuta Actions → Publicar NothingTV con ese tag. El workflow compila, valida que tag y `versionName` coincidan y adjunta `NothingTV.apk` al release. Necesita los secretos `NOTHINGTV_KEYSTORE_BASE64` y `NOTHINGTV_KEYSTORE_PASSWORD`, cargados desde la `.local.jks` y `.local.pass` privadas. Nunca añadas esos archivos al repositorio. Usa siempre la misma clave con la que se instaló la app; si cambia, Android rechazará la actualización.

## Procedencia

El código y los recursos originales de NothingTV se distribuyen bajo MIT; consulta [LICENSE](LICENSE). Los componentes heredados conservan sus avisos y licencias propios: CleanYourTV y Everything OS, MIT; Doto, OFL 1.1; y los iconos de Simple Icons, CC0 según `icons/LICENSE.md`. Las marcas e iconos de terceros no quedan licenciados por este archivo.

- [CleanYourTV](https://github.com/Gathin23/cleanyourtv), licencia MIT de Gathin. Se adapta Order.java para persistir favoritos de forma atómica. Se implementan la biblioteca, la ocultación local y la recuperación del foco a partir del comportamiento de MainActivity.java. Se excluyen las herramientas de limpieza y sustitución del launcher.
- [Everything OS](https://github.com/DavidRedz10/dot-tv-launcher), licencia MIT del repositorio con aviso de Ansub Khan. Se adaptan Ui, G, MainActivity, Mono, Media, Dream, SleepAdmin, el manifiesto y la vista previa. Se excluye HomeButton y la configuración externa por intents. Doto 700 y 900 se distribuyen sin modificar con OFL 1.1.
- Los textos completos de licencias y atribuciones están en assets/ y dentro del APK. No se incluye Outfit.

La cabecera muestra el nombre de la WiFi si Android concede ubicación precisa y los accesorios Bluetooth conectados salvo el mando de la TV. Opciones → Bluetooth muestra sus nombres y batería cuando está disponible. No se escanean dispositivos ni se consultan coordenadas del dispositivo.
