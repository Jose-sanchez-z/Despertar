# Despertar

Aplicación Android nativa en español. Paquete `com.despertar.app`, Android 8.0 (API 26) en adelante, destino y compilación API 35. Funciona sin conexión, sin analíticas y sin permiso de Internet. Las respuestas y los ajustes se guardan en el dispositivo. El respaldo automático del sistema está desactivado.

## Obtener el APK

El flujo [build-apk.yml](.github/workflows/build-apk.yml) se activa con un push o manualmente desde **Actions → Despertar APK → Run workflow** cuando esté disponible en la rama predeterminada. Tras una ejecución correcta, descarga **Despertar-APK** en Artifacts, descomprime el archivo e instala `app-debug.apk`. Es una variante de depuración.

Para conservar los datos al actualizar, configura antes de la primera instalación los cuatro secretos del repositorio en **Settings → Secrets and variables → Actions**.

| Secreto | Contenido |
| --- | --- |
| KEYSTORE_B64 | Almacén de claves en base64, sin saltos de línea |
| KEYSTORE_PASSWORD | Contraseña del almacén |
| KEY_ALIAS | Alias de la clave |
| KEY_PASSWORD | Contraseña de la clave |

Usa una clave dedicada a estas pruebas y guarda una copia segura. Si falta un secreto se usa la firma debug del entorno, que puede variar entre ejecuciones. Android rechaza una actualización con otra firma. Antes de desinstalar, exporta los datos. El flujo temporal elimina el almacén al acabar. Protege los cambios al flujo y al código de compilación cuando uses secretos.

Para una compilación local instala JDK 21, Gradle 8.11.1 y el SDK de Android. Indica la ubicación del SDK mediante ANDROID_HOME o local.properties. Desde la raíz, con las licencias del SDK aceptadas, usa

```sh
sdkmanager "platforms;android-35" "build-tools;35.0.0"
gradle testDebugUnitTest --no-daemon
gradle assembleDebug --no-daemon
```

Se genera `app/build/outputs/apk/debug/app-debug.apk`. No se necesita wrapper. AGP 8.7.3, Kotlin y compilador Compose 2.0.21, KSP 2.0.21-1.0.28, Compose BOM 2024.10.01 y Material 3 1.3.1. El bytecode se configura para JVM 17. El catálogo contiene las demás versiones. Room exporta en `app/schemas`. La migración 1→2 añade las tarjetas y 2→3 incorpora Biblia, índice FTS4 y datos personales. Los esquemas iniciales se prepararon a partir del modelo. El esquema 3 lo generará KSP al compilar. El flujo guarda estos archivos en el artefacto Despertar-Room.

## Biblia personal · versión 1.1

En la pestaña **Biblia**, continúa desde tu última posición o usa el selector de libros y capítulos. Puedes escribir `Jn 3:16-18`, `1 Co 13:4-7` o `Salmos 23`. La búsqueda por palabras usa prefijos normalizados con FTS4. Combina términos separados por espacios y permite filtrar por libro y testamento.

- Desliza hacia los lados o usa Anterior y Siguiente. Abre **Aa · Ajustes** para configurar Playfair Display, tamaño, interlineado, márgenes, alineación, lectura continua en bloques, tema, brillo, pantalla y marcado automático. El brillo propio se revierte al salir.
- Toca un número o el texto y luego otro versículo para seleccionar un rango del capítulo. Desplaza la barra horizontal para ver todas las acciones. Los seis colores permiten subrayar y quitar porciones de un rango. Para modificar una nota, toca el versículo inicial con el símbolo de lápiz. El rombo indica un marcador.
- **Usar en un widget** permite elegir una instancia o definir el pasaje para nuevos widgets. En el editor puedes quitar la lectura fija. **Notificar a diario** crea una regla editable en Notificaciones. Confrontación y Memorizar aceptan referencias locales.
- En **Biblia** puedes cambiar el origen de Hoy. Las selecciones vacías vuelven al catálogo de versículos.
- El avance utiliza los versículos de los capítulos distintos leídos. Puedes registrar cada relectura. Desmarcar quita el capítulo del porcentaje actual y conserva las sesiones históricas y el trabajo del plan. Las rachas se calculan en la zona horaria actual. El calendario semanal y el mapa de 90 días usan la fecha local registrada al leer. Al iniciar otro ciclo puedes seguir consultando el anterior.
- En **Planes** elige Biblia en 365 días, Nuevo Testamento en 90, Evangelios en 30, Salmos y Proverbios en 31 o un plan personalizado por libros o rango y días de la semana. Hay un plan activo a la vez. Se reparten capítulos enteros por peso en versículos y orden canónico. El número de días no puede superar el de capítulos. Reajustar conserva las lecturas hechas y reparte el resto a partir de hoy. Si el calendario venció, se reutiliza el número de días pendientes.
- El recordatorio del plan consulta las tareas de hoy al dispararse. Se aplican el silencio, el límite diario y los permisos habituales. Los widgets **Continuar leyendo** y **Plan de hoy** abren el lector o el plan. Su actualización en segundo plano depende de Android.

## Lectura y práctica

- **Hoy** conserva la lectura del día hasta que pidas otra. El icono de imagen guarda un fondo PNG del tamaño de pantalla y Compartir genera una imagen de 1080 × 1350. En **Más → Widgets** puedes cambiar la plantilla de ambos.
- **Biblioteca** acepta palabras, autor y referencias como `Juan 3:16`, `1 Corintios 13:4-7` y `Salmos 23`. Las filas ocultas se pueden recuperar. Los filtros horizontales se desplazan. Pulsa el texto para abrir la lectura.
- **Confrontación** y **Responder** guardan la respuesta y una copia de la lectura. **Diario** permite buscar y exportar las respuestas. **Memorizar** comienza con una tarjeta disponible. Un acierto avanza una caja y un fallo vuelve a la primera. Los plazos por caja son 1, 2, 4, 8 y 16 días.
- **Ajustes** ofrece tema claro, propósito, nacimiento y meta. Las fechas usan AAAA-MM-DD. El porcentaje del año incluye el día actual.
- Añade los widgets desde el lanzador. Redimensiona a 2×2, 3×2, 4×2, 2×4 o 4×4 según la cuadrícula. El centro abre la lectura. Los bordes superior e inferior y el botón de giro piden otra. El widget temporal usa los datos de Ajustes. WorkManager actualiza en intervalos de 1 a 24 horas, sujetos a la batería. El cambio al desbloquear requiere un proceso activo.

## Redmi 13C y HyperOS

1. Abre **Más → Que no me falle en Xiaomi**. Autoriza notificaciones y revisa los canales. Activa alarmas exactas si quieres reducir retrasos. Sin ese permiso la app usa alarmas inexactas.
2. Si quieres recordatorios en segundo plano, permite el inicio automático, revisa la exclusión de batería y selecciona Sin restricciones. Fija Despertar en Recientes con el candado si está disponible. Los nombres cambian entre versiones.
3. Envía la prueba inmediata. Después crea una regla a unos minutos de distancia, fuera del silencio, y apaga la pantalla. Comprueba Otra, Favorito y Responder. Repite tras reiniciar y desbloquear el teléfono.
4. Las ventanas nocturnas pertenecen al día de inicio. El silencio por defecto va de 22:00 a 07:00. Dos horas de silencio iguales lo desactivan. El límite diario se aplica a los avisos programados. La selección excluye hasta 12 lecturas recientes cuando hay alternativas. WorkManager revisa las alarmas cada tres horas. Doze, el apagado forzado y HyperOS pueden retrasar o impedir entregas.

## Datos, fuentes y licencia

La instalación inicial carga el catálogo y las frases, después procesa la Biblia en segundo plano por lotes de 300 dentro de una transacción. Se leen las filas JSON en flujo. Los identificadores estables preservan favoritos y tarjetas anteriores. Las frases de origen bíblico guardan referencias estructuradas. Sólo se conservan aparte las modificaciones personales. La tabla de búsqueda indexa el texto normalizado.

El archivo `app/src/main/assets/canon.json` contiene los 66 libros en orden, testamentos, abreviaturas y recuentos. Cada edición empaquetada requiere un archivo `<id>.manifest.json` de dominio público, con fuente verificable, y `<id>.json` en el mismo directorio. Hay soporte de almacenamiento por traducción. La interfaz usa RV1909. El importador de ediciones se ejecuta al iniciar y exige un incremento de la versión al actualizar una edición. Es independiente del selector de versículos personales. Ejemplo de formato del archivo de edición, abreviado a una fila

```json
[{"book":1,"chapter":1,"verse":1,"text":"Texto de la fuente verificada"}]
```

Antes de empaquetar, usa `python3 tools/validate_bible.py ruta/al/archivo.json`. Sin argumento valida RV1909. El validador exige filas consecutivas, texto presente, números enteros y los recuentos del catálogo. Para otra versificación, cotejar primero los límites de cada capítulo y preparar la correspondencia de referencias. El validador comprueba estructura, no autenticidad ni licencias.

- `voz.json` contiene 150 frases originales y 100 preguntas sin atribuciones.
- `rv1909.json` incluye 31.084 textos de los 66 libros de la Reina-Valera de 1909, de dominio público. La [fuente digital SpaRV](https://github.com/scrollmapper/bible_databases/blob/master/formats/json/SpaRV.json) identifica la edición. Se tradujeron los nombres de los libros y se mantuvo la numeración de la fuente. SHA-256 del JSON original `94675a8b71785e4468918227b2496f9c7d407be658190e47795bdd5daade953d`. Véase [licencia de Scrollmapper](LICENSE-Scrollmapper.txt).
- Se excluyeron las 18 entradas sin texto de esa digitalización. Son Números 12:16 y 29:40, 1 Samuel 23:29, 2 Samuel 20:26, 2 Crónicas 33:25, Job 35:16, 38:39-41 y 40:20-24, Oseas 11:12, Jonás 1:17, Hechos 19:41 y 2 Corintios 13:14. La división en versículos puede variar. No se rellenaron con otras ediciones.
- [Inter](https://github.com/google/fonts/tree/main/ofl/inter) y [Playfair Display](https://github.com/google/fonts/tree/main/ofl/playfairdisplay) se incluyen bajo SIL OFL 1.1. Las licencias viajan en `assets/licenses`.

Para añadir versículos propios desde Ajustes selecciona un archivo UTF-8 con esta estructura. Usa texto de dominio público o que puedas reproducir.

```json
{"version":1,"verses":[{"reference":"Juan 3:16","text":"Texto de ejemplo para sustituir"}]}
```

El importador exige una referencia individual por entrada. Una nueva importación con la misma referencia propia conserva la primera. Las entradas propias son independientes de las incluidas.

Los respaldos JSON v2 se guardan en claro mediante el selector de Android, hasta 32 MiB. Incluyen las frases propias, cambios sobre el catálogo incluido, diario, tarjetas, ajustes y diseños de los widgets. También incluyen planes y sus días, avance, ciclos, sesiones, notas, subrayados, marcadores y posición del lector. El texto de la edición y el índice se reconstruyen localmente. Las ediciones y respuestas personales sí se conservan. Una copia anterior v1 puede restaurarse, pero no contiene los nuevos datos de Biblia personal. Haz una copia v2 antes de reemplazarlos. Se comprueban estructura, versión, claves, referencias y rangos antes de confirmar. Los diseños individuales se asocian a los identificadores del lanzador. En otro teléfono hay que volver a colocar los widgets. El archivo que exporta el Diario sólo contiene respuestas. Para restaurar usa el respaldo completo.

## Alcance de la revisión

Se validaron el paquete y su correspondencia con los textos anteriores, y se comprobó la migración SQL sobre SQLite temporal. No se compiló ni ejecutó la aplicación. Las 21 pruebas JVM incluyen referencias, FTS4 con SQLite JDBC, validación del catálogo, planes, avance, rachas y respaldos. Quedan pendientes la ejecución JUnit en GitHub Actions y la comprobación en dispositivo. En el Redmi conviene verificar tanto el primer arranque como la actualización con la misma firma, la vuelta desde segundo plano, la entrega de recordatorios con pantalla apagada y la restauración de una copia v2.
