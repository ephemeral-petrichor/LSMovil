# LSMovil

**Un juego para Android que enseña Lengua de Señas Mexicana (LSM).** Un personaje en 3D hace la seña, tú la reconoces y la haces frente a la cámara. El teléfono revisa tus manos sin enviar ninguna imagen.

![Versión 3.4.1](https://img.shields.io/badge/versión-3.4.1-17568C)
![Android 7.0 o posterior](https://img.shields.io/badge/Android-7.0%2B-1E7A3E)
![Java 17](https://img.shields.io/badge/Java-17-855600)
[![Licencia MIT](https://img.shields.io/badge/licencia-MIT-0B6A71)](LICENSE)

![Elección de personaje, ruta, seña y vitrina](docs/img/pantallas.webp)

| 110 señas | 16 temas | 100 % en el teléfono | Sin cuenta ni compras |
| :---: | :---: | :---: | :---: |
| 27 letras, 10 números y 73 palabras | todos abiertos desde el inicio | funciona sin conexión | todo se gana aprendiendo |

Nació como proyecto modular en la Universidad de Guadalajara (2025B) y es software libre.

> **Falta la revisión de personas sordas.** Ninguna persona sorda usuaria de la LSM ha validado todavía el contenido. Es la contribución que más necesitamos. Si ves una seña incorrecta o conoces otra variante, [cuéntanos](https://github.com/ephemeral-petrichor/LSMovil/issues/new/choose).

**Contenido:** [Qué puedes hacer](#qué-puedes-hacer) · [Qué se aprende](#qué-se-aprende) · [Cómo te revisa la cámara](#cómo-te-revisa-la-cámara) · [Límites](#límites) · [Instalar](#instalar) · [Desarrollo](#desarrollo) · [Documentación](#documentación) · [Equipo](#equipo)

## Qué puedes hacer

| Sección | Para qué sirve |
| --- | --- |
| **Ruta** | Lecciones de hasta cinco señas nuevas, con preguntas mezcladas y repaso a 1, 3, 7, 16 y 35 días. |
| **Explorar** | Diccionario con búsqueda. Cada seña trae su animación, cómo se hace, el error más común, la expresión de la cara y con cuáles se confunde. |
| **Deletrear** | Deletreas con la mano y aparece el texto, libre o por retos. |
| **Juntos** | Juego frente a frente con un solo teléfono, mensajes deletreados que se mandan por cualquier chat y videos de señas para compartir. No hay perfiles públicos ni contacto con desconocidos. |
| **Perfil** | Avance, 15 logros, vitrina, vestidor, ajustes y respaldo opcional. |

### El personaje

- Mujer u hombre, con anatomía realista. Los movimientos parten de grabaciones de señantes reales y se ajustan a la anatomía y a la descripción de cada seña.
- Se puede girar, acercar, pausar, ver en cámara lenta, invertir y mirar desde los ojos de quien hace la seña.
- Cada dedo tiene siempre el mismo color, también en los textos. Los dedos que se mueven dejan una estela.
- La cara muestra la expresión en las 15 palabras que la tienen descrita en una fuente publicada, y dice cuál es.

### Los premios

- **Vitrina:** cada seña es una pieza que pasa de barro a talavera, jade y oro cuando la recuerdas después de más días.
- **Vestidor:** ropa, peinados, accesorios y ocho lugares.
- **Relámpago:** reconoce señas rápido, con o sin reloj.
- **Tres retos al día.** El que no se termina deja su lugar al siguiente.

No hay vidas, tablas de posiciones, compras, azar ni nada que se pierda. El motivo está en [Aprendizaje](docs/APRENDIZAJE.md).

### Para más personas

Modo para personas zurdas, textos para lector de pantalla, tema claro y oscuro, sonidos opcionales, letra grande, pantallas anchas y horizontales. Si el teléfono no puede con el 3D, o si prefieres apagarlo, un dibujo hace la misma seña. La cámara siempre se puede saltar.

## Qué se aprende

| Grupo | Temas |
| --- | --- |
| **Letras (27)** | Vocales · Dedos arriba · Puños y curvas · De lado y hacia abajo · Letras con movimiento (J, K, Ñ, Q, X, Z) |
| **Números (10)** | Del 1 al 5 · Del 6 al 10 |
| **Palabras (73)** | Personas y familia · Preguntas y respuestas · Cuándo · Días de la semana · Acciones · Animales · Cómo te sientes · Meses · Salud |

## Cómo te revisa la cámara

```mermaid
flowchart LR
    A[Cámara] --> B[MediaPipe<br>puntos de manos y cara]
    B --> C{¿Qué se practica?}
    C -->|Letra| D[Dos redes pequeñas]
    C -->|Número| E[Reglas de dedos]
    C -->|Palabra| F[Comparación con<br>la animación pedida]
    D --> G[Una corrección a la vez]
    E --> G
    F --> G
```

Todo ocurre en el teléfono. Las correcciones son concretas: «dobla el dedo anular», «sube la mano», «muestra también la otra mano».

| Qué | Resultado | Cómo se midió |
| --- | --- | --- |
| Letras quietas | 95.1 % | Validación cruzada con 20 personas; nadie está en el entrenamiento y en la prueba a la vez |
| Letras con movimiento | 94.7 % | Igual, con 1 242 videos |
| Palabras | 73 de 73 | **Con el personaje 3D** frente a los detectores reales, no con personas |
| Números | Sin medir | Usan reglas geométricas |

El detalle por letra, los pares difíciles y los datos están en la [ficha del modelo](docs/MODELO.md).

## Límites

- **No sustituye a docentes sordos ni a intérpretes.**
- No enseña la gramática de la LSM. La cara muestra la expresión de cada seña suelta, no los cambios que marcan una oración, como una pregunta o una negación completa.
- La cara del personaje se construyó a partir de descripciones escritas, no de grabaciones. En 36 palabras no encontramos ninguna: ahí queda neutra y la aplicación lo dice.
- Las palabras provienen de **una sola persona señante**. La LSM varía según la región y la edad.
- La práctica de palabras **todavía no se ha medido con personas**. No revisa la cara, confunde palabras que solo cambian en la letra inicial, como algunos meses, y «mamá», «sí» y «yo» pueden contar con la mano casi quieta.

## Instalar

Todavía no hay una versión publicada para descargar. Por ahora se compila desde el código.

Necesitas JDK 17, el SDK de Android 35 y un teléfono o emulador con Android 7.0 o posterior.

```bash
git clone https://github.com/ephemeral-petrichor/LSMovil.git
cd LSMovil
./gradlew installDebug
```

En Windows usa `gradlew.bat installDebug`. No hace falta configurar Firebase: sin él, la aplicación funciona completa y la sección de cuenta avisa que no está activa.

## Desarrollo

| Tarea | Comando |
| --- | --- |
| Pruebas unitarias | `./gradlew testDebugUnitTest` |
| Análisis de código | `./gradlew lintDebug` |
| Reconocimiento con fotos y videos reales, en un teléfono o emulador | `./gradlew connectedDebugAndroidTest` |
| APK para compartir | `./gradlew assembleRelease` |

Los APK quedan en `app/build/outputs/apk/`. El que termina en `arm64-v8a` pesa cerca de 45 MB y sirve para casi todos los teléfonos actuales. El `universal` sirve para cualquiera y pesa más.

### Con qué está hecha

| Parte | Tecnología |
| --- | --- |
| Aplicación | Java 17, vistas de Material 3 con ViewBinding, CameraX |
| Personaje | Filament, con mallas y materiales propios generados en Blender y Python |
| Visión | MediaPipe Tasks (Hand Landmarker y BlazeFace) y dos redes evaluadas en Java puro |
| Animaciones | Python y PyTorch: ajuste de manos, brazos y verificación contra las descripciones |
| Cuenta opcional | Firebase Authentication y Cloud Firestore |

### Dónde está cada cosa

```
app/src/main/java/com/example/lsmovil
├── catalog      Señas, temas y animaciones
├── domain       Lecciones, repaso, juegos, retos y premios
├── vision       De puntos de la mano a "sí, es la A"
├── data         Avance y ajustes guardados en el teléfono
├── three        Personaje y lugares en 3D
├── account      Cuenta opcional
└── ui           Pantallas y vistas propias
app/src/main/assets   Catálogo de señas, animaciones, modelos y mallas
ml                    Entrenamiento, animaciones y verificación
ml/avatar             Construcción del personaje y los lugares
docs                  Arquitectura, aprendizaje y modelo
```

Lo que decide algo es Java puro y tiene pruebas; lo que toca Android solo conecta y dibuja. El contenido se edita en un solo lugar: `app/src/main/assets/senas/catalogo.json`.

<details>
<summary><strong>Firmar una versión</strong></summary>

Crea `keystore.properties` en la raíz del proyecto. Git lo ignora.

```properties
storeFile=ruta/a/tu.keystore
storePassword=...
keyAlias=...
keyPassword=...
```

Sin ese archivo, la versión *release* se firma con la clave de depuración. Sirve para probar, no para distribuir.

</details>

<details>
<summary><strong>Activar las cuentas</strong></summary>

1. Crea un proyecto en [Firebase](https://console.firebase.google.com/) y registra la aplicación `com.example.lsmovil`.
2. Activa *Authentication* con correo y Google, y *Cloud Firestore*.
3. Para usar Google, agrega la huella SHA-1 de tu clave.
4. Descarga `google-services.json` y colócalo en `app/`. Git lo ignora.
5. Publica las reglas de [firestore.rules](firestore.rules). Sin ellas, los datos de las personas pueden quedar expuestos.

</details>

## Documentación

| Documento | Responde |
| --- | --- |
| [Historial de cambios](CHANGELOG.md) | Qué cambió en cada versión |
| [Arquitectura](docs/ARQUITECTURA.md) | Cómo se conectan los paquetes, la cámara y el 3D, y el formato de los archivos |
| [Aprendizaje](docs/APRENDIZAJE.md) | Por qué las lecciones y los premios son así, con referencias |
| [Modelo](docs/MODELO.md) | Datos, entrenamiento, resultados y cómo reproducirlos |
| [Personaje en 3D](ml/avatar/README.md) | Cómo se construyen el personaje y los lugares |
| [Privacidad](PRIVACY.md) | Qué se guarda y qué no |
| [Créditos](CREDITS.md) | Datos, materiales y licencias |

## Contribuir

Lo que más ayuda es **revisar señas**, y no hace falta saber programar. La guía está en [CONTRIBUTING.md](CONTRIBUTING.md).

## Equipo

- Alan Raul Arellano Gonzalez ([@ephemeral-petrichor](https://github.com/ephemeral-petrichor))
- Alberto Leonel Mejía Hernández
- Diego Alejandro Guzmán Paniagua ([@MrBreadWater73](https://github.com/MrBreadWater73))

## Licencia

El código usa la licencia [MIT](LICENSE). Los datos, la tipografía y otros materiales tienen sus propias licencias en [CREDITS.md](CREDITS.md).
