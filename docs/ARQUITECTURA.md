# Arquitectura

Una aplicación de un solo módulo, en Java, con vistas de Material 3. La regla principal: **lo que decide algo es Java puro y tiene pruebas; lo que toca Android solo conecta y dibuja.**

```
com.example.lsmovil
├── catalog      Señas, unidades y animaciones. Java puro.
├── domain       Lecciones, repaso, juegos, retos y premios. Java puro.
├── vision       De puntos de la mano a "sí, es la A". Java puro, salvo HandTracker.
├── data         Avance y ajustes guardados en el teléfono.
├── three        El personaje y los lugares en 3D, con Filament.
├── account      Cuenta opcional. Firebase queda detrás de AccountGateway.
└── ui           Pantallas y vistas propias.
```

`LsmApp` crea los objetos compartidos. No hay inyección de dependencias porque son seis.

## De la cámara a la respuesta

1. `CameraFragment` abre la cámara y muestra los estados de permiso, carga y error.
2. `HandTracker` pasa cada imagen a MediaPipe en un hilo aparte y entrega una `Scene`: cada mano es un `HandFrame` con 21 puntos en píxeles. Si llegan imágenes de más, se descartan. Para las palabras busca dos manos y además la cara, que dice dónde está el cuerpo y qué tamaño tiene.
3. `HandFrame` convierte la mano izquierda en su espejo. Desde aquí todo trata con manos derechas.
4. `Features` calcula la entrada de los modelos: 139 valores para una mano quieta y 629 para un movimiento.
5. `LetterReader` consulta las dos redes. `NumberRules` reconoce números por los dedos estirados, sin red.
6. `PracticeEngine` junta el resultado con `SignJudge`, que exige sostener la seña, y con `Coach`, que elige una sola corrección.

Las palabras siguen otro camino, porque no hay datos para entrenar una red. `WordMatcher` compara los últimos segundos con la animación de **la palabra que se pidió**: forma de los dedos, lugar respecto a la cara, dirección de la mano y recorrido. Tolera otro ritmo, otro tamaño, la mano contraria y que un círculo empiece en cualquier punto. No adivina qué palabra es. También elige la corrección: primero que se vea bien a la persona, luego el lugar, los dedos, la palma y el movimiento. En las lecciones, las palabras con cámara van juntas al final, para apoyar el teléfono una sola vez.

La imagen se analiza **sin invertir**, también con la cámara frontal. Solo la vista previa se ve como espejo. El significado de "Left" y "Right" en MediaPipe se decide en `Handedness` y en ningún otro lugar. `RecognitionTest` lo comprueba con fotos y videos reales. `WordCameraTest` pone al personaje 3D frente a los detectores y revisa las palabras de principio a fin.

Los umbrales están en `VisionConfig`. No los bajes para que pase una prueba.

## Aprendizaje

`LessonPlanner` arma la lista de ejercicios y `LessonSession` la recorre. `LearnerState` guarda, por seña, dos habilidades separadas: reconocerla y hacerla. Las rachas no se guardan: se calculan a partir de los días con actividad, así que juntar dos teléfonos nunca las rompe. `ProgressMerge` da lo mismo en cualquier orden y aunque se repita.

## Pantallas

`MainActivity` tiene cinco secciones. Al cambiar de sección se destruye su vista, y con ella se libera la cámara. Las demás pantallas son actividades. Una lección a medias sobrevive a girar el teléfono y a que Android cierre la aplicación.

Sin 3D, `HandPainter` dibuja la mano. Compara la profundidad de los dedos justo donde se cruzan, porque eso distingue la S (pulgar por delante) de la T (pulgar entre los dedos).

## 3D

`SignWindow` y `SignPlayer` muestran señas sin saber cómo: dentro hay un `SignerStage` (3D) o un `PoseView` (dibujo), los dos detrás de `SignStage`. Se usa el dibujo si el teléfono no tiene OpenGL ES 3.0, si tiene poca memoria, si el motor no arranca o si la persona apaga el 3D.

1. `Pose` convierte un cuadro de la grabación en puntos del mundo: manos, codos, ojos y hombros. La unidad es el ancho de hombros. Los brazos ya vienen resueltos en `poses.bin`, también los de las letras. Las letras que apuntan de lado o hacia abajo se hacen más cerca del pecho, así que la cámara sigue a la mano entre letras cuando se sale del encuadre.
2. `Skeleton` pasa los 21 puntos de cada mano a 25 huesos. Cada hueso toma el camino más corto, y así los dedos no se tuercen. Solo gira sobre sí misma la base del pulgar, que es lo que le permite cruzar la palma.
3. `Signer` mueve cabeza, manos y ropa, y mezcla la forma de mujer u hombre. Las mangas son tubos (`Tube`) que nacen dentro del tronco y se doblan en cada cuadro.
   `Trail` dibuja las estelas de los dedos. `Tips` decide cuáles se mueven lo suficiente para tener una y cuáles son los dedos principales: los que están estirados. Si la mano va toda abierta o toda cerrada, el medio representa a todos. Las estelas principales se ven nítidas; las demás son más tenues, suaves y cortas, y desaparecen donde pasa una más importante para que los colores no se encimen.
4. `Face` dice qué hacen la cara y la cabeza en cada seña. `Pose` lo lleva junto con las manos, así que un gesto empieza y termina con el mismo movimiento que ellas.
5. `Stage` abre la ventana, la luz y la cámara. `Lens` calcula el encuadre para que la mano nunca quede cortada. Una mano que baja a descansar no cuenta.

**Entre dos poses la mano gira en la muñeca** (`Pose.blend`). Mezclar los puntos en línea recta la encoge a mitad del camino.

`Studio` es el motor. Existe uno solo, vive en el hilo principal y se cierra 30 segundos después de la última pantalla con 3D. Seis reglas que costaron errores:

- **Nunca esperes al controlador gráfico.** `flushAndWait` congela la aplicación mientras se preparan los materiales. Lo que hay que soltar se entrega a `Studio.later`, y los `Renderer` se reutilizan.
- **No mandes imágenes si el controlador va atrasado** (`Studio.isBehind`). Su cola es pequeña. Si se llena mientras prepara materiales, `beginFrame` detiene el hilo principal y Android avisa que la aplicación no responde.
- **Prepara la escena antes de `beginFrame`.** Ahí se envían colores y patrones. Un cambio posterior sale en la foto siguiente.
- **Muestra la ventana cuando llegue la primera imagen,** no cuando se pide. Mientras tanto se ve una foto del lugar.
- **No reutilices un búfer hasta que el controlador avise** (`Tube`, `Trail`). Si se escribe antes, una foto sale con las mangas de la siguiente.
- **La última foto necesita más cuadros.** El controlador devuelve cada fotografía durante un cuadro posterior, así que `Portraits` sigue dibujando hasta recibirlas todas.

Si llegan menos de la mitad de las imágenes esperadas en cuatro mediciones seguidas, `Stage` baja la calidad por pasos: primero el brillo y los bordes suaves; después, la nitidez y las sombras.

**El cuerpo se oculta solo en la vista propia,** cuando la cámara está detrás de él. Por eso `SignerStage` limita cuánto se puede girar en las demás vistas: sin ese límite, el personaje desaparecía al arrastrar.

`Portraits` toma fotografías con el mismo motor para listas, botones y premios, y las guarda en la caché. `Film` pide una fotografía por cuadro para los videos que arma `SignMovie`.

## Juntos

No hay servidor. `SecretMessage` convierte hasta 24 letras en un código con verificación que viaja por cualquier chat. **No es cifrado:** solo evita leer la respuesta de un vistazo. `PairGame` reparte los turnos del juego frente a frente.

## Premios

`Wardrobe` dice qué abre cada artículo y lo calcula a partir del avance; no se guarda una lista de lo ganado, así que no puede contradecirse. `Piece` traduce la caja de repaso al material de la vitrina. `Challenge` elige los tres retos según la fecha, iguales en todos los teléfonos.

## Cuenta

`AccountGateway` tiene dos versiones: una con Firebase y otra vacía, para cuando no hay `google-services.json`. Las reglas de [`firestore.rules`](../firestore.rules) solo dejan que cada persona lea y escriba lo suyo. Pasaron 13 de 13 casos en el emulador oficial de Firestore.

## Archivos

Todos los binarios son *little-endian*.

### `assets/senas/catalogo.json`

Unidades, letras, números, palabras y lista de palabras para deletrear. Es el único lugar donde se edita el contenido.

El campo `face` de una palabra describe la cara y exige una fuente publicada:

| Caso | Contenido |
| --- | --- |
| Hay un gesto descrito | `marks` (de 0 a 1, con los nombres de `Face.Mark`), `how` en palabras y `source` con la página |
| La fuente describe la seña y no menciona ningún gesto | Solo `source` |
| No encontramos descripción | No se pone `face`. La cara queda neutra y la pantalla lo dice. |

El giro de cabeza de «no» y «nunca» y el asentimiento de «sí» ya vienen en la grabación, por eso están en `how` pero no en `marks`.

### `assets/senas/poses.bin` y `camara.bin`

`poses.bin` tiene las 110 señas que se muestran. Sus manos pasaron por `ml/hands_fit.py`, que les da huesos de largo fijo, articulaciones que doblan como las reales y dedos que no se atraviesan. Después, `ml/body_fit.py` busca un brazo posible para cada cuadro: el codo cuelga, nada atraviesa el cuerpo y las manos van a donde dice la descripción de `catalogo.json`. `camara.bin` tiene las letras y los números tal como los vio el rastreador. La práctica con cámara de letras y números compara contra ese archivo, porque la cámara ve las manos con los mismos defectos.

Los dos usan casi el mismo formato:

| Campo | Tipo |
| --- | --- |
| Identificador del formato | `int32`: `0x4C534D52` en `poses.bin`, `0x4C534D51` en `camara.bin` |
| Número de señas | `int32` |

Por cada seña:

| Campo | Tipo |
| --- | --- |
| Largo del id y su texto | `int16` + UTF-8 |
| Opciones | `byte`: bit 0 = la seña necesita a toda la persona (palabras y números), bit 1 = tiene movimiento |
| Número de cuadros | `int16` |
| Cuadros por segundo × 10 | `int16` |
| Cuadro de la portada, solo en `poses.bin` | `int16` |

Por cada cuadro:

| Campo | Tipo |
| --- | --- |
| Hay mano derecha, hay mano izquierda | `byte`, `byte` |
| Mano derecha | 63 × `int16` (x, y, z de 21 puntos) |
| Mano izquierda | 63 × `int16`. Siempre está, aunque no haya mano. |
| Cuerpo: siempre en `poses.bin`; en `camara.bin`, solo si el bit 0 está activo | 45 × `int16` (x, y, z de los 15 puntos que nombra `PoseFrame`) |

El valor real es `int16 / 4096`. La y crece hacia abajo y una z menor está más cerca. Las señas de una mano caben en [-1, 1]. En las que incluyen cuerpo, el origen es el punto medio de los hombros y la unidad es el ancho de hombros. La vista es de frente a una persona diestra, sin espejo.

Ids: `L_A` a `L_Z`, `L_NN` para la Ñ, `N_1` a `N_10` y `W_` más la palabra.

### `assets/tres`

Lo generan los programas de [`ml/avatar`](../ml/avatar/README.md). No se edita a mano.

| Archivo | Contenido |
| --- | --- |
| `cuerpo.bin`, `peinados.bin`, `manos.bin` | Mallas. Identificador `0x4C534D34`; el orden de los campos está en `PartData`. |
| `huesos.bin` | Los 25 huesos de cada mano en reposo, `float32`. |
| `*.filamat` | Materiales compilados con `matc` de **la misma versión de Filament** que usa la aplicación. |
| Un `.webp` y un `.ktx` por lugar | El fondo y sus reflejos. `lugares.json` guarda la luz. |

### `assets/modelo/letras_*.bin`

Redes pequeñas que evalúa `Mlp`.

| Campo | Tipo |
| --- | --- |
| Identificador del formato | `int32` = `0x4C534D31` |
| Número de clases y sus nombres | `int32`, y por clase `int16` + UTF-8. `_` significa "ninguna". |
| Número de entradas | `int32` |
| Media y desviación | `float32[]`, `float32[]` |
| Número de capas | `int32` |
| Por capa | `int32` entradas, `int32` salidas, `float32[entradas × salidas]` por filas, `float32[salidas]` |

Hay ReLU entre capas y softmax al final. Las pruebas de `app/src/test/resources/paridad` comparan el resultado en Java con el del entrenamiento.
