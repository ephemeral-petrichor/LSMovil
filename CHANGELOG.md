# Historial de cambios

Todos los cambios importantes de LSMovil. El formato sigue [Keep a Changelog](https://keepachangelog.com/es-ES/1.1.0/) y los números, [versionado semántico](https://semver.org/lang/es/).

Las versiones 2.0.0 a 3.4.1 se desarrollaron seguidas y entraron juntas al repositorio. Por eso Git tiene un commit por cada parte de la aplicación, no uno por versión.

| Versión | Fecha | En una línea |
| --- | --- | --- |
| [3.4.1](#341---2026-12-26) | 2026-12-26 | Cada seña coincide con su descripción |
| [3.4.0](#340---2026-12-26) | 2026-12-26 | Las 110 señas se practican con la cámara |
| [3.3.0](#330---2026-12-24) | 2026-12-24 | Manos que doblan como las reales |
| [3.2.0](#320---2026-12-24) | 2026-12-24 | Personaje con anatomía realista, mujer u hombre |
| [3.1.0](#310---2026-12-24) | 2026-12-24 | Expresión de la cara, con fuentes |
| [3.0.0](#300---2026-12-24) | 2026-12-24 | Personaje en 3D, juegos y sección Juntos |
| [2.0.0](#200---2026-12-23) | 2026-12-23 | Aplicación nueva, sin conexión y sin cuenta |
| [1.0.0](#100---2025-10-30) | 2025-10-30 | Prototipo del proyecto modular |

## [Sin publicar]

### Corregido

- El enlace al código apunta a la dirección actual del repositorio.

### Pendiente

- Revisión del contenido por personas sordas usuarias de la LSM.
- Medir la práctica con cámara con personas reales.

## [3.4.1] - 2026-12-26

### Agregado

- `ml/check.py` mide las animaciones contra lo que dice cada descripción: 761 comprobaciones de dedos, contactos, direcciones, recorridos y cuerpo. Al principio fallaban 43; ahora se cumplen todas.

### Corregido

- **K, X, 5, 9 y 10:** el movimiento no era el descrito.
- **R y «rápido»:** los dedos estaban juntos, no cruzados.
- **E, «enero» y «emergencia»:** el pulgar quedaba fuera. «Emergencia» tampoco cruzaba las manos.
- **«Estudiar» y «confundido»:** se hacen frente a la cara.
- **«Esposo» y «esposa»:** las manos ya no se atraviesan al unirse.
- La cámara acepta «ahora» y «emergencia»: 73 de 73 palabras con el personaje 3D frente a los detectores reales.

## [3.4.0] - 2026-12-26

### Agregado

- Práctica con cámara de las 73 palabras. Busca las dos manos y la cara, compara con la animación y da una corrección a la vez, como «sube la mano».
- Las palabras con cámara van juntas al final de la lección, para apoyar el teléfono una sola vez.

### Cambiado

- Donde la grabación y la descripción no coincidían, el movimiento sigue a la descripción.
- Cada seña tiene una portada elegida de nuevo.

### Corregido

- Codos que se doblaban mal en M, N, Ñ, «caminar» y «camarón».
- Manos y brazos que atravesaban el cuerpo.
- Sin 3D, el cuerpo desaparecía al acercar la imagen.
- Algunas portadas salían con las mangas de otra seña.

## [3.3.0] - 2026-12-24

### Cambiado

- Todas las manos se ajustan a una anatomía real: huesos de largo fijo, límites en las articulaciones y dedos que se tocan donde la seña lo pide.
- Los dedos principales dejan una estela nítida; los demás, una más corta y tenue. Los colores ya no se enciman.

### Corregido

- Pulgar que se doblaba de lado y uña mal orientada.
- Muñeca quebrada en C, M, N y Ñ.
- La mano se separaba de la manga en letras rápidas como X y Z.

## [3.2.0] - 2026-12-24

### Agregado

- Personaje con anatomía realista, mujer u hombre, sobre modelos CC0 de Blender Studio.
- Estelas de color en los dedos que se mueven, también en los videos.
- Secciones que se compactan en cada seña, en Explorar y en la vitrina.
- Más detalle en piel, manos, telas y peinados.

### Corregido

- El personaje desaparecía al girarlo.
- La aplicación dejaba de responder al exportar un video.

## [3.1.0] - 2026-12-24

### Agregado

- Expresión de la cara en 15 palabras, cada una con la fuente publicada de donde sale.
- Sección «La cara» en cada palabra. Si no encontramos una descripción, la aplicación lo dice.

### Corregido

- El personaje sonreía mientras hacía cualquier seña.
- El consejo de «¿cómo?» pedía fruncir las cejas; la gramática indica levantarlas.

## [3.0.0] - 2026-12-24

### Agregado

- Personaje en 3D que se puede girar, acercar, ver en cámara lenta y mirar desde sus ojos.
- Descripción detallada de las 73 palabras.
- **Juntos:** juego frente a frente, mensajes deletreados y videos de señas para compartir.
- Relámpago, retos diarios, 15 logros, vestidor, ocho lugares y vitrina.

## [2.0.0] - 2026-12-23

Aplicación nueva. No conserva pantallas ni modelos de la 1.0.

### Agregado

- 27 letras, 10 números y 73 palabras, con animaciones que parten de grabaciones reales con licencia abierta.
- Lecciones cortas, repaso espaciado, diccionario con búsqueda y deletreo.
- Reconocimiento en el teléfono de las 27 letras y los 10 números.
- Tema claro y oscuro, modo para personas zurdas y textos para lector de pantalla.
- Licencias, créditos, privacidad, plantillas de avisos e integración continua.

### Cambiado

- Funciona sin conexión y sin cuenta. Antes exigía iniciar sesión.
- Firebase es opcional para usar la aplicación y para compilarla.

### Eliminado

- OpenCV, TensorFlow Lite y el modelo de 9 clases.
- Imágenes fijas que no coincidían con su texto en K, Q y Ñ.

### Seguridad

- `firestore.rules` solo deja que cada persona lea y escriba sus datos.

## [1.0.0] - 2025-10-30

Prototipo del proyecto modular, desarrollado entre el 11 y el 30 de octubre de 2025.

### Agregado

- Inicio de sesión con correo y Google mediante Firebase.
- Módulos de abecedario y números con imágenes fijas.
- Práctica y traducción con cámara, con un modelo de TensorFlow Lite que reconocía A, E, I, O, U, 1, 2 y 3.
- Traducción en pantalla horizontal, con cámara frontal.
