# Auditoría de NothingTV · 29 de diciembre de 2026

Revisión de la copia local de desarrollo de NothingTV 1.2.6 (código 9) sobre una Thomson 240G. La APK de prueba conserva el identificador y la firma de la app instalada. Las mediciones son anteriores a la publicación de 1.2.7. El punto de partida incluye las modificaciones locales de diseño, reloj y previsión que ya estaban en la TV antes de esta auditoría.

## Resultado en la TV

Se midió el proceso de NothingTV con `dumpsys gfxinfo` y `dumpsys meminfo`. En cada recorrido se empezó en el primer favorito de Inicio, con tema claro, fondo dinámico y reloj Fluido. Se reiniciaron los contadores antes de cada tramo. La secuencia de navegación fueron cuatro pulsaciones a la derecha y cuatro a la izquierda, con pausas de 280 ms entre órdenes ADB y un segundo de espera al final.

| Tramo | Fotogramas | Mediana | Percentil 95 | Fuera de plazo según Android |
|---|---:|---:|---:|---:|
| Reposo inicial, 6 s | 47 | 38 ms | 38 ms | 47 |
| Reposo final, 6 s | 30 | 32 ms | 32 ms | 30 |
| Navegación inicial | 177 | 17 ms | 19 ms | 8 |
| Navegación final, primera pasada | 175 | 17 ms | 20 ms | 11 |
| Repetición 1 | 175 | 16 ms | 17 ms | 3 |
| Repetición 2 | 178 | 16 ms | 18 ms | 5 |
| Repetición 3 | 178 | 17 ms | 19 ms | 5 |

En reposo se dibujó un 36 % menos de fotogramas. Es una reducción de trabajo programado. No se midió consumo eléctrico. Android clasificó todos los fotogramas de reposo como tardíos en ambas muestras. Durante la navegación, 24 de 706 fotogramas finales quedaron fuera de plazo (3,4 %), frente a 8 de 177 iniciales (4,5 %). La primera pasada final fue peor que la inicial. Las muestras no bastan para garantizar una mejora uniforme. El contador de latencia alta de entrada también varió entre 17 y 144 en las cuatro pasadas finales, frente a 49 al inicio. No equivale al tiempo de respuesta del mando.

La memoria PSS pasó de una muestra inicial de 100 438 KiB a 115 492 y 115 952 KiB tras las pruebas de navegación y 104 856 KiB tras regresar de Netflix. Se observó una actividad viva en la última medición. La PSS incluye memoria compartida y gráfica. No se ha demostrado una reducción de memoria ni descartado una fuga mediante una prueba prolongada.

Para medir la vuelta se abrió Netflix sin reproducir títulos y se volvió con `am start -W -n com.aaronsr.nothingtv/.MainActivity`. El valor TotalTime con el proceso vivo fue 129 ms inicialmente y 124 y 96 ms en la compilación final. Se vio un pico de 297 ms en una compilación intermedia. Estas medidas no incluyen el tiempo de arranque de Netflix ni el procesamiento del botón físico HOME.

## Hallazgos y correcciones

| Área | Hallazgo | Cambio y verificación |
|---|---|---|
| Dibujo de Inicio y biblioteca | Cada pulso ambiental reconstruía las filas de apps y carátulas. | En Android 10 o superior con aceleración se reutilizan las órdenes de dibujo mediante RowDisplayList. Se invalidan ante contenido nuevo y se dibuja directamente durante las transiciones. En Android 8 y 9 se mantiene el recorrido directo. La GPU aún compone la escena. |
| Fondo y clima | La animación ambiental competía con el movimiento del mando. | Se redujo la cadencia ambiental a unos cinco dibujos por segundo, se agruparon puntos por opacidad y se evita otra petición de dibujo durante transiciones activas. La navegación conserva el ritmo del compositor. |
| Apertura | La app se abría sin respuesta visual propia. | OK amplía el icono hasta cuatro unidades por lado. Al soltar, se solicita a Android una entrada de 165 ms y una salida de 150 ms sin esperar a la animación. Android puede sustituir la transición de ventana. Mantener OK conserva el menú. |
| Regreso y foco | La consulta síncrona de paquetes, etiquetas y orden bloqueaba el regreso. | Se usa el último catálogo y se actualiza en segundo plano con un identificador de solicitud. Los observadores vuelven tras una breve espera. Se guarda el último favorito por paquete. Se comprobó el retorno a Netflix en favoritos y en la segunda fila de Aplicaciones. |
| Carátulas y logos | Una actualización de canales olvidaba descargas en curso. Los PNG externos podían decodificarse a su tamaño original. | Se conserva el registro de peticiones en curso. El límite de imágenes incluye carátulas y resplandores, con 8 MiB en total. Se reduce bajo presión de memoria. El muestreo de PNG externos limita su dimensión antes de procesarlos. |
| Ciclo de vida | Había tareas de dibujo y resultados asíncronos que podían quedar pendientes al salir. | Se cancelan las tareas ambientales y la pulsación larga al pausar. Se descartan resultados obsoletos y se protegen los diálogos de actualización tras la destrucción de la actividad. |
| Construcción y regresiones | Las pruebas se ejecutaban manualmente. | Se añadió RenderTest a test.sh y una etapa de pruebas antes de cargar las claves en el flujo de publicación. La ejecución local pasó. No se ejecutó el flujo remoto. |

## Otras áreas revisadas y riesgos pendientes

1. **Prioridad alta · Inicio en frío y entrada.** MainActivity todavía consulta el inventario inicial y las entradas HDMI en el hilo principal. La reconstrucción del catálogo en frío debe conservar el foco aunque las carátulas lleguen tarde. Hace falta medir desde arranque real y con bibliotecas grandes. Para separar el retraso de GPU, entrada y servicios conviene una traza de sistema en la TV.
2. **Prioridad alta · Memoria prolongada.** Repetir aperturas durante 30 minutos con las mismas imágenes y registrar PSS, memoria gráfica, número de actividades y descartes de caché. Los límites de las carátulas no incluyen todos los iconos, texturas del sistema ni decodificaciones en curso. La caché de iconos usa un límite por cantidad.
3. **Prioridad media · Actualizaciones.** Se revisaron la consulta de GitHub, la comprobación de paquete y versión, PackageInstaller y UpdateInstallReceiver. Queda garantizar cierre de streams y abandono de sesiones en todos los fallos de instalación y probar una descarga interrumpida. Las actualizaciones siguen sujetas a la comprobación de firma de Android. No se instaló una versión remota.
4. **Prioridad media · Permisos y servicios.** Se revisaron el manifiesto, el filtro de HomeRedirect, Media, Accessories, Dream y SleepAdmin. La redirección depende del nombre de la actividad de Google TV. Bluetooth y los ajustes rápidos recurren a métodos dependientes del fabricante. No se han cambiado permisos, salvapantallas ni administrador. Queda probar revocaciones, reinicio y otras versiones de Android.
5. **Prioridad media · Datos externos.** Suggestions limita tamaño y resolución de las imágenes y restringe los enlaces a la aplicación de origen. La consulta de canales sigue leyendo todas las columnas. Forecast y la ubicación se consultan fuera de la interfaz. Falta probar ausencia prolongada de red, cambios de ciudad con peticiones concurrentes y transición de medianoche. No se verificó la disponibilidad de metadatos de todos los proveedores.
6. **Prioridad media · Mantenimiento.** MainActivity reúne navegación, dibujo, actualización y servicios. Conviene extraer primero el actualizador y el catálogo, con pruebas de ciclo de vida. Se revisaron Order, Mono, ClockFaces, Ui, G, Navigation y el generador de vistas previas. La vista Java2D no reproduce el compositor Android ni todas las fuentes y animaciones.
7. **Distribución.** Se revisaron build.sh, test.sh, connect.sh, tv.sh, el manifiesto, los XML y el flujo de publicación. La clave local y la configuración del dispositivo no están en el índice Git. El proyecto conserva referencias a APIs obsoletas y advertencias de compatibilidad Java 8. Revisar la documentación del servicio de accesibilidad y sus permisos antes de cada publicación. Esta revisión no equivale a una certificación legal o de seguridad.

## Verificación reproducible

- Ejecutar `./test.sh` y `./build.sh`. El primero regenera las vistas de ejemplo. En esta revisión se ejecutó sobre una copia aislada para preservar las imágenes del repositorio. Pasaron 2 430 configuraciones, 201 tamaños de biblioteca, orden, duplicados, expansión centrada, retorno y reutilización de filas. La prueba JVM simula la reutilización. La ejecución de RenderNode se comprobó en la Thomson.
- Pasaron la validación XML, la sintaxis de scripts con Bash, `git diff --check` y la verificación de firma APK v2 y v3. No se generó una nueva clave.
- En la TV se probaron apertura de Netflix desde favoritos y biblioteca, retorno al foco, navegación rápida, menú por pulsación larga y cambio de tema. Se restauró el modo automático. La comparación no cubre todos los tipos de app ni el arranque tras matar el proceso deliberadamente.
- Para repetir la medición, con la TV desocupada y el primer favorito seleccionado, ejecutar el bloque en una terminal con el dispositivo ya autorizado. Las órdenes solo desplazan el foco y reinician las estadísticas del proceso.

```bash
tv=$(cat device/serial)
adb -s "$tv" shell '
pkg=com.aaronsr.nothingtv
dumpsys gfxinfo "$pkg" reset >/dev/null
sleep 6
dumpsys gfxinfo "$pkg" | sed -n "7,16p"
dumpsys gfxinfo "$pkg" reset >/dev/null
for key in 22 22 22 22 21 21 21 21; do
    input keyevent "$key"
    sleep .28
done
sleep 1
dumpsys gfxinfo "$pkg" | sed -n "7,16p"
dumpsys meminfo "$pkg" | grep "TOTAL PSS"
'
```
