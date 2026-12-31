# Cómo contribuir

## Lo que más ayuda: revisar señas

Si eres una persona sorda usuaria de la LSM, docente o intérprete, tu revisión vale más que cualquier línea de código. No necesitas saber programar.

1. Abre la aplicación y busca la seña en **Explorar**.
2. Si algo está mal o en tu región se hace de otra forma, abre un aviso con la plantilla **Corregir una seña**.
3. Cuéntanos la región y, si puedes, agrega un video tuyo o una fuente. Sube solo videos en los que apareces tú o que tienen permiso.

Una variante regional no es un error. Queremos registrarla como variante.

## Código

1. Crea una rama a partir de `main`.
2. Haz un cambio por *pull request* y explica qué problema resuelve.
3. Ejecuta `./gradlew testDebugUnitTest lintDebug` antes de enviarlo.
4. Si cambia una pantalla, agrega capturas en tema claro, oscuro y con letra grande.

Convenciones:

- Java 17 y vistas con ViewBinding. Los nombres y comentarios van en inglés.
- Los textos de la aplicación van en `strings.xml`, en español de México y de tú.
- Si cambias algo en `three`, lee antes la sección 3D de [docs/ARQUITECTURA.md](docs/ARQUITECTURA.md) y pruébalo en un teléfono real.
- `catalog`, `domain` y casi todo `vision` son Java puro. Lo nuevo ahí necesita pruebas.
- Mensajes de commit con [Conventional Commits](https://www.conventionalcommits.org/es/).

## Contenido

- Escribe con tus palabras. No copies textos, dibujos ni fotografías de diccionarios sin permiso por escrito.
- No uses imágenes generadas con IA para enseñar una seña.
- Los datos nuevos necesitan una licencia abierta y el consentimiento de quien aparece. Anótalos en `CREDITS.md`.

## Diseño

La aplicación no usa vidas, tablas de posiciones, compras, azar ni avisos que hagan sentir culpa. El motivo está en [docs/APRENDIZAJE.md](docs/APRENDIZAJE.md).
