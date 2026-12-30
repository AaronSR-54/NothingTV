# NothingTV

Launcher en Java para Android TV 8 o posterior. El paquete `com.aaronsr.nothingtv` se abre desde Aplicaciones y puede elegirse como inicio del sistema. En televisores que priorizan Google TV, activa «Inicio automático de NothingTV» en Ajustes → Accesibilidad. El servicio abre NothingTV al arrancar y cuando aparece la pantalla de inicio de Google TV. Solo escucha cambios de ventana de Google TV y no solicita acceso al contenido de las ventanas. Para detener la redirección, desactiva el servicio en el mismo menú.

NothingTV es un proyecto independiente; no está afiliado, patrocinado ni aprobado por Nothing Technology Limited, Google, Amazon, Netflix ni los demás titulares de marcas mencionados. Los nombres e iconos de apps se usan para identificarlas. Las marcas y sus derechos siguen perteneciendo a sus titulares.

## Instalar NothingTV y personalizar los logos con una IA

Copia este prompt en un asistente con acceso a una terminal. Necesitarás un ordenador con ADB, la TV en la misma red de confianza y la posibilidad de aceptar avisos en el televisor. Si el asistente no tiene acceso local, puede guiarte para ejecutar los comandos.

```text
Ayúdame a instalar NothingTV en mi Android TV o Google TV desde cero, crear mis iconos monocromos y dejar configuradas las funciones que elija. Si ya está instalado, actualízalo conservando mis datos. Usa este proyecto como referencia: https://github.com/AaronSR-54/NothingTV

1. Pregúntame el sistema operativo de mi ordenador y el modelo de la TV. Guíame para habilitar las opciones de desarrollador y conectar Android Platform Tools por ADB. Si mi TV ofrece vinculación inalámbrica, usa el puerto de emparejamiento para adb pair y el puerto de conexión para adb connect. Introduciré yo el código en la terminal. Comprueba el modelo con adb -s SERIAL shell getprop ro.product.model y usa adb -s SERIAL para todas las operaciones. Si no tienes terminal o acceso a mi red local, dame los comandos para mi sistema.

2. Descarga NothingTV.apk de https://github.com/AaronSR-54/NothingTV/releases/latest. Comprueba con aapt o apkanalyzer que su identificador es com.aaronsr.nothingtv y comprueba su firma con apksigner si están disponibles las herramientas del SDK. Si la publicación usa otro identificador o Android rechaza la firma, detente y explícame el motivo. Instala con adb -s SERIAL install -r NothingTV.apk y abre con adb -s SERIAL shell am start -n com.aaronsr.nothingtv/.MainActivity. Mantén instalado y habilitado el launcher de fábrica.

3. Haz un inventario de las apps visibles en la Biblioteca y relaciona cada nombre con su identificador de paquete real. Confirma los nombres dudosos conmigo. Pregúntame si quiero personalizar todas o solo algunas. Usa como referencia los iconos que yo proporcione, los del APK instalado cuando puedan extraerse localmente o recursos con licencia compatible. Si falta una referencia fiable, propón un pictograma propio. Muéstrame una vista previa del conjunto antes de copiarlo a la TV.

4. Prepara cada logo como PNG de 448 × 448 píxeles, con una silueta negra sobre fondo blanco, márgenes y suficiente grosor para que los detalles sobrevivan al modo de puntos. El archivo debe llamarse exactamente <identificador-de-paquete>.png. Evita sombras y degradados. Crea la carpeta de destino si hace falta y copia allí solo los PNG seleccionados: /sdcard/Android/data/com.aaronsr.nothingtv/files/icons/. Usa adb -s SERIAL push RUTA_DEL_PNG CARPETA_DE_DESTINO. Si ya tengo un PNG con el mismo nombre, conserva una copia antes de sustituirlo. Comprueba los resultados en Inicio y Biblioteca usando los modos Liso y Puntos. El modo Original muestra el icono instalado de cada app.

5. Pregúntame qué tema, modo de iconos, ciudad del tiempo, favoritos y orden quiero. Configura también, si lo pido, las fuentes de Para ti, apps ocultas y nombres de las entradas HDMI. Hazlo desde NothingTV con el mando o guiándome por la interfaz, sin editar sus archivos privados. Configura el inicio del sistema si la TV permite elegirlo. Si Google TV conserva su pantalla de inicio, ofréceme activar Inicio automático de NothingTV desde Accesibilidad.

6. Pídeme que confirme en la TV solo los accesos de las funciones que quiera usar: notificaciones para Reproduciendo ahora, dispositivos cercanos para Bluetooth, ubicación precisa para el nombre de la Wi-Fi, lectura de programación para Para ti cuando el sistema la ofrezca e instalación de apps desconocidas para las actualizaciones desde NothingTV.

7. Comprueba que puedo abrir una app, volver con Home, entrar en Biblioteca y ver mis iconos. Comprueba el tiempo, las recomendaciones y el reproductor si los configuré y hay contenido disponible. Si quiero probar el arranque en frío, acuerda conmigo cuándo reiniciar la TV. Dime qué quedó configurado, qué requiere una acción en el televisor y cómo guardar una copia local de mis PNG para otra instalación.
```

Consulta también la [guía de iconos](icons/README.md).

## Prueba en la Thomson

Pon el ordenador y la TV en la misma red de confianza. En Ajustes → Sistema → Información pulsa siete veces Compilación de Android TV si aún no ves Opciones para desarrolladores. Activa la depuración inalámbrica si está disponible.

- Si hay emparejamiento, elige Vincular dispositivo mediante código y ejecuta `adb pair IP:PUERTO_DE_VINCULACIÓN`. Introduce el código en la terminal. Después usa el puerto de conexión que muestra la pantalla principal de depuración inalámbrica.
- Si el firmware solo ofrece depuración USB o de red, habilítala y comprueba si admite ADB por el puerto 5555. Acepta en la TV el aviso del ordenador que acabas de conectar. El puerto puede estar cerrado en algunos firmwares.

Desde este directorio ejecuta `./tv.sh IP:PUERTO`. Sin argumentos busca por mDNS la TV guardada y reutiliza la última conexión. Para limitarte a comprobar la conexión y clonar las referencias usa `./connect.sh IP:PUERTO`. Ambos repositorios se descargan en references/ sin ejecutar sus instaladores.

El script de prueba exige el modelo Thomson 240G. Instala el APK firmado, comprueba el manejador de Inicio, reinicia solo NothingTV, simula pulsaciones y guarda cinco capturas, tiempos de inicio, gfxinfo y Logcat del UID en device/. No uses el mando durante la prueba. Si se detiene, consulta la última carpeta. Las capturas pueden contener datos personales. No se suben a ningún servicio. Al terminar puedes cerrar la conexión con `adb disconnect IP:PUERTO` y apagar la depuración en la TV.

## Mando

- Izquierda y derecha cambian el foco. Desde favoritos, pulsa Arriba hasta llegar al encabezado y elige el engranaje a la derecha para abrir el panel rápido de Google TV. Si el sistema bloquea el despliegue, se abren los ajustes completos, desde ese mismo botón. Desde ese botón, Izquierda lleva a Opciones y después al selector de tema (pantalla para sistema, sol para claro y luna para oscuro). Cada pulsación de OK cambia al siguiente tema y solo se muestra el icono activo. Desde favoritos, Abajo recorre Continuar viendo, Para ti y las entradas disponibles. Inicio se desplaza para mantener visible la fila enfocada.
- Pulsa OK para abrir. Mantén OK en un favorito para abrir el menú y elige Mover favorito, Quitar de favoritos o Información. Información abre la ficha de la app en Ajustes de Android, donde puedes pulsar Forzar detención. Al moverlo, pulsa OK o Atrás para guardar. En el selector del encabezado, Izquierda y Derecha cambian entre **Inicio**, **Aplicaciones** y **Tiempo** sin pulsar OK. Desde Inicio, Izquierda salta al engranaje y Derecha desde el engranaje vuelve a Inicio. INFO abre la previsión. Usa el botón **+** al final de la fila o **Opciones → Apps favoritas** para elegir hasta ocho favoritos.
- Continuar viendo reúne los títulos empezados que comparten las apps. Al enfocar una portada, el encabezado muestra los minutos restantes y el progreso si están disponibles. Mantén OK sobre una tarjeta para ocultarla y recupérala desde **Opciones → Títulos ocultos**.
- Mantén OK en una entrada HDMI para darle nombre. Se muestran hasta cuatro entradas físicas detectadas.
- Biblioteca muestra hasta 28 apps por página en una cuadrícula de 7 x 4. Avanza con las flechas. Mantén OK para fijar, quitar, ocultar solo en NothingTV o consultar información. Atrás vuelve. El botón Y de un gamepad abre directamente la biblioteca.
- Menú u Opciones permite elegir iconos lisos, de puntos u originales, todos circulares, cambiar la ciudad, recuperar las apps ocultas y elegir el reloj y el fondo dinámico. Una ciudad vacía desactiva el clima. Al configurarla se consulta Open-Meteo por HTTPS. La hora sigue el formato del sistema.
- Opciones → Sistema → Actualizaciones consulta la última versión de GitHub Releases. Descarga `NothingTV.apk` y abre el instalador de Android; la primera vez puede pedir permiso para instalar apps desconocidas.
- Al detectar una sesión multimedia, los controles aparecen en el espacio del reloj. El acceso a notificaciones, el administrador para el temporizador aproximado y el salvapantallas son opcionales y no se activan al instalar.
- Atrás desde el inicio sale de NothingTV.

## Desarrollo

Consulta la [auditoría de rendimiento y navegación](AUDITORIA.md) para ver las mediciones, sus límites y las pruebas en la TV.

Se necesita JDK 21, zip, OpenSSL, rsvg-convert (librsvg2-bin en Ubuntu), plataforma Android 35 y Build Tools 35.0.0. El SDK se busca en ~/android-sdk o en PUNTO_SDK. No hace falta Gradle.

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
