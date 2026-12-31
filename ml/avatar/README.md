# Personaje y lugares en 3D

Estos programas construyen todo lo que hay en `app/src/main/assets/tres`. No hace falta ejecutarlos para compilar la aplicación.

| Archivo | Qué hace |
| --- | --- |
| `build.py` | Modela cabeza, cejas, ojos, peinados, ropa, accesorios y manos. Escribe las mallas y los huesos. |
| `anatomy.py` | Lee los dos cuerpos reales, mide la cara y define los gestos y la caída de la tela. |
| `detail.py` | Relieve de las manos: líneas de la palma, nudillos, tendones y uñas. |
| `scenes.py` | Modela los ocho lugares y los dibuja con Cycles. |
| `pack.py` | Copia todo a la aplicación y calcula la luz de cada lugar. |
| `materials/*.mat` | Piel, ojos, cabello, tela, objetos, cristal, fondo, partículas y estelas. |

## Qué necesitas

- Python con `bpy` (`pip install bpy`), que trae Blender.
- [Human Base Meshes](https://www.blender.org/download/demo-files/) 1.4.1 de Blender Studio (CC0).
- La carpeta `generic-hand` de [`@webxr-input-profiles/assets`](https://github.com/immersive-web/webxr-input-profiles) (MIT).
- `matc` y `cmgen` de [Filament](https://github.com/google/filament/releases), **de la misma versión** que `libs.versions.toml`. Con otra versión la aplicación no puede leer los materiales.

## Pasos

```bash
python ml/avatar/build.py human_base_meshes_bundle.blend generic-hand mallas
python ml/avatar/scenes.py cmgen lugares
python ml/avatar/pack.py cmgen mallas lugares app/src/main/assets/tres
for m in skin eye hair cloth thing glass backdrop particle trail; do
  matc -p mobile -a opengl -o app/src/main/assets/tres/$m.filamat ml/avatar/materials/$m.mat
done
./gradlew testDebugUnitTest
```

Usa carpetas de salida fuera del repositorio. `SceneDataTest` revisa las mallas, que cada lugar tenga sus archivos y que las 110 señas muevan los huesos sin deformarlos. También mide que ningún dedo cambie de largo ni doble más de lo que dobla uno real.

Para rehacer solo una parte, agrega `--only cuerpo`, `--only peinados` o `--only manos` a `build.py`.

## Anatomía

Los dos cuerpos realistas de Human Base Meshes, una mujer y un hombre, tienen **las mismas caras en el mismo orden**. Por eso el hombre es una forma de la mujer, vértice por vértice, y todos los gestos sirven para ambos. Se alinean por los ojos.

- Las medidas de `anatomy.py` están en metros, con el cero a la altura de los ojos. Si cambias el modelo base, hay que medir de nuevo ojos, labios y mandíbula.
- La ropa se construye sobre el tronco. `Body.drape` hace que cuelgue y no siga cada forma del cuerpo.
- `Signer` y `Pose` repiten cuatro datos de `anatomy.py`: base del cráneo, ojos, hombros y superficie de la cara. Cámbialos juntos.

## Formas

| Malla | Formas, en orden |
| --- | --- |
| Cabeza | parpadeo, sonrisa, cejas arriba, ceño, boca abierta, mejillas infladas, comisuras abajo, labios redondeados, hombre |
| Cejas | arriba, ceño, hombre |
| Peinados | aplastado bajo la gorra, hombre |
| Ropa | hombre |

`Signer` las usa **por su posición en la lista**. El formato de las mallas es `LSM4`: cada forma guarda solo los vértices que mueve.

## Color de los vértices

Guarda máscaras, no colores. `x` y `y` cambian según la malla, `z` es cuánta luz llega y `w` es un dato extra: el lado de la palma en las manos, dientes y lengua en la cabeza, y el lugar alrededor del mechón en el cabello.

En los materiales, el relieve se calcula con precisión `highp` y en pixeles. Con la precisión normal, muchos teléfonos redondean las diferencias a cero y la superficie sale plana o negra.

## Agregar un artículo al vestidor

1. Modélalo en `build.py` y vuelve a generar las mallas. Un color nuevo solo necesita `Paint3.java`.
2. Enséñale a `Signer.wear` a ponerlo.
3. Agrégalo en `Wardrobe` con lo que lo abre, y su nombre en `strings.xml` como `item_<id>`. `RewardsTest` avisa si falta algo.

Si un diseño viene de un pueblo o una comunidad, no lo copies sin permiso. Los patrones actuales son figuras geométricas generales, no reproducen piezas de nadie.
