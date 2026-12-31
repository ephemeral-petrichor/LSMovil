# Créditos

## Datos

Los tres conjuntos se publicaron con licencia [CC BY 4.0](https://creativecommons.org/licenses/by/4.0/deed.es). Los procesamos: extrajimos puntos de la mano y del cuerpo, los normalizamos, los suavizamos y entrenamos modelos con ellos. **Sus autores no participan en esta aplicación ni la respaldan.**

| Datos | Autoría | Uso |
| --- | --- | --- |
| [Alfabeto estático de la LSM](https://doi.org/10.5281/zenodo.10067509) | Ricardo Morfín | Modelo y animaciones de 21 letras. 21 fotos en las pruebas. |
| [Letras dinámicas de la LSM](https://doi.org/10.5281/zenodo.19154645) | Navarrete-López y Lopez-Nava | Modelo y animaciones de J, K, Ñ, Q, X y Z. 6 videos en las pruebas. |
| [MSL-150](https://doi.org/10.5281/zenodo.17783312) | Armando de Jesús Becerril Carrillo, Universidad Anáhuac México | Animaciones de números y palabras. |

La aplicación no incluye videos ni fotos de las personas señantes. Las fotos y los videos de prueba están solo en `app/src/androidTest`.

## Textos

Las descripciones de las señas son propias. Se contrastaron con *Manos con Voz. Diccionario de Lengua de Señas Mexicana* (Serafín García y González Pérez, 2011), sin copiar sus textos ni sus imágenes.

La expresión de la cara de cada palabra se tomó de dos fuentes, citadas con su página en la aplicación. La redacción es propia y no se usaron sus imágenes:

- [Diccionario de Lengua de Señas Mexicana de la Ciudad de México](https://pdh.cdmx.gob.mx/storage/app/media/banner/Dic_LSM%202.pdf) (2017).
- [Gramática de la Lengua de Señas Mexicana](https://repositorio.colmex.mx/downloads/th83kz62t?locale=es), Miroslava Cruz Aldrete (tesis de doctorado, El Colegio de México, 2008).

## Personaje y lugares en 3D

| Material | Autoría y licencia | Uso |
| --- | --- | --- |
| [Human Base Meshes](https://www.blender.org/download/demo-files/) | Blender Studio, CC0 | La cabeza y el cuerpo de la mujer y del hombre, modificados. |
| [WebXR Input Profiles, mano genérica](https://github.com/immersive-web/webxr-input-profiles) | Copyright (c) 2019 Amazon, [MIT](app/src/main/assets/licencias/WebXR-manos-MIT.txt) | Las manos y sus huesos, modificados. |

El cabello, la ropa, los accesorios, los lugares y los materiales son propios. Se construyen con los programas de [`ml/avatar`](ml/avatar/README.md) y Blender. Los movimientos salen de los datos de arriba. Los sonidos se sintetizaron para esta aplicación.

## Mascota

Las poses se generaron con Codex, de OpenAI, a partir del diseño original del equipo. Ninguna imagen generada con IA se usa para enseñar señas.

## Software y tipografía

| Componente | Licencia |
| --- | --- |
| [MediaPipe](https://github.com/google-ai-edge/mediapipe) y sus modelos Hand Landmarker y BlazeFace | Apache 2.0 |
| [Material Symbols](https://github.com/google/material-design-icons) | Apache 2.0 |
| [Filament](https://github.com/google/filament), motor 3D | Apache 2.0 |
| AndroidX, CameraX y Material Components | Apache 2.0 |
| [Lexend](https://github.com/googlefonts/lexend) | [SIL OFL 1.1](app/src/main/assets/licencias/Lexend-OFL.txt) |
| SDK de Firebase para Android | Apache 2.0, y condiciones del servicio de Google |
