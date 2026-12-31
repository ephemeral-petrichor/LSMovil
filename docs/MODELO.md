# Ficha del modelo

LSMovil reconoce el abecedario dactilológico de la LSM y revisa la práctica de números y palabras en el teléfono, sin enviar video a ningún servidor.

```
cámara -> MediaPipe Hand Landmarker -> 21 puntos de la mano -> rasgos -> red pequeña -> letra
```

| Componente | Qué reconoce | Tamaño |
|---|---|---|
| `letras_estaticas.bin` | A B C D E F G H I L M N O P R S T U V W Y | 78 KB |
| `letras_movimiento.bin` | J K Ñ Q X Z y «sin movimiento» | 267 KB |
| Reglas de dedos (Java) | Números del 1 al 10 | — |
| Comparación con la animación (Java) | Si la persona hace la palabra que se le pidió, entre 73 | — |
| `blaze_face_short_range.tflite` (Google) | Dónde está la cara, solo para las palabras | 230 KB |

Las dos redes son perceptrones de 96 y 48 neuronas, ejecutados en Java puro (`vision/`).

## Resultados

Validación cruzada de 5 particiones **agrupada por persona**: quien aparece en la prueba nunca aparece en el entrenamiento. Es una medida más exigente que separar imágenes al azar, porque imágenes casi iguales de una misma persona inflan el resultado.

| | Muestras | Personas | Exactitud | Precisión con confianza > 0.9 | Cobertura con confianza > 0.9 |
|---|---|---|---|---|---|
| Letras estáticas | 25 197 imágenes | 20 | 95.1 % | 98.5 % | 90.5 % |
| Letras con movimiento | 1 242 videos | 20 | 94.7 % | 97.7 % | 88.8 % |

Los modelos que incluye la app se entrenaron después con las 20 personas. Por eso las fotos y los videos de `app/src/androidTest` solo comprueban que el reconocimiento funciona en un teléfono: **no miden la exactitud con personas nuevas**. Eso lo estima la tabla.

El detalle por letra y las matrices de confusión están en [`ml/metrics.json`](../ml/metrics.json).

**Pares difíciles**

- U y R, M y N, S y T: la diferencia es la posición de un solo dedo.
- K y Q: comparten el giro de muñeca. La Q es la letra más débil (83 %). La app revisa además si el dedo medio está extendido.

## Palabras

Solo hay grabaciones de una persona señante, y con eso no se puede entrenar un modelo que sirva para otras. Por eso la app no reconoce palabras: **comprueba una sola, la que pidió**, comparándola con la animación (`WordMatcher`).

| Prueba | Aceptadas |
|---|---|
| 6 personas **simuladas** por palabra, con otro tamaño, ritmo, postura, mano y ruido | 438 de 438 |
| El personaje 3D frente a los detectores reales, en un emulador | 73 de 73 |
| Otra palabra en lugar de la pedida, vista por los detectores reales (menos es mejor) | 4.9 % |

**Ninguna de estas pruebas se hizo con personas.** Dicen que el camino completo funciona, no qué tan bien funciona con alguien frente a su teléfono. Los umbrales se ajustaron con estos mismos datos.

- Las palabras que solo cambian en la letra inicial, como enero y septiembre, se confunden entre sí.
- «Mamá», «sí» y «yo» se mueven tan poco que una mano quieta puede contar como correcta.
- No se revisa la expresión de la cara.
- La cara se detecta bien hasta unos 2 metros.

`WordStudyTest` repite las mediciones.

## Lo que estos números no dicen

- Los datos se grabaron con fondo verde e iluminación controlada. En un cuarto real, con poca luz o a contraluz, el resultado será menor. **No lo hemos medido.**
- Las imágenes en las que MediaPipe no encontró la mano (menos del 1 %) no cuentan en la tabla.
- Los números usan reglas geométricas y no tienen una evaluación con personas.
- Una letra marcada como incorrecta puede estar bien hecha. La app sirve para practicar, no para calificar.

## Datos

| Conjunto | Uso | Licencia |
|---|---|---|
| [Mexican Sign Language Alphabet, static](https://doi.org/10.5281/zenodo.10067509) | Entrenamiento y poses de letras | CC BY 4.0 |
| [Mexican Sign Language Alphabet, dynamic](https://doi.org/10.5281/zenodo.19154645) | Entrenamiento y animaciones de J K Ñ Q X Z | CC BY 4.0 |
| [MSL-150](https://doi.org/10.5281/zenodo.17783312) | Animaciones de números y palabras | CC BY 4.0 |

**Cambios realizados:** extrajimos puntos de la mano, tomamos 1 de cada 11 imágenes estáticas, normalizamos, suavizamos y elegimos una grabación de referencia por seña. Los autores de los datos no avalan esta app.

## Reproducir

Desde `ml/`, con Python 3.12:

```sh
pip install -r requirements.txt
# descarga y descomprime los dos conjuntos del abecedario desde Zenodo
python extract.py static MSL-ABC
python extract.py motion MSL-dynamic-signs-frontal MSL-dynamic-signs-perfil
python train.py validate   # escribe metrics.json
python train.py export     # escribe los .bin de app/src/main/assets/modelo
```

`python train.py references` elige una grabación real por letra (`letters_ref.json`). `words.py` descarga las palabras de MSL-150 y arma `grabadas.bin`. Los dos últimos pasos les dan anatomía a las manos y a los brazos. El segundo necesita PyTorch:

```sh
python hands_fit.py grabadas.bin ../app/src/main/assets/tres/huesos.bin manos.bin --camera=../app/src/main/assets/senas/camara.bin
python body_fit.py manos.bin ../app/src/main/assets/tres/cuerpo.bin ../app/src/main/assets/senas/poses.bin
```

Las reglas de cada seña salen de las descripciones de `catalogo.json`: `shapes.py` dice cómo van los dedos, y `moves.py`, qué toca qué, hacia dónde apunta cada mano y qué camino sigue. Donde la grabación y la descripción no coinciden, manda la descripción. Si corriges una, revisa también esas tablas y comprueba el resultado:

```sh
python check.py ../app/src/main/assets/senas/poses.bin ../app/src/main/assets/tres/cuerpo.bin
```

`check.py` mide en el archivo final lo que dice cada descripción (dedos, contactos, direcciones, recorridos y que nada atraviese el cuerpo): 761 comprobaciones en las 110 señas. Son medidas con tolerancia, así que mira también las señas en la app, y no sustituyen la revisión de personas sordas.

Si cambias `features.py`, cambia también su versión en Java: las pruebas de paridad en `app/src/test` fallan si dejan de coincidir.
