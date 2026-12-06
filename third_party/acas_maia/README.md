# Upstream DoppelMaia port, work in progress

These files are copied from Psyyke/A.C.A.S commit `95c0d0014d6ca1bfcd17ffee37dc9d5e902ec764` (GPL-3.0; see COPYING). The app separately packages a modified runtime in `app/src/main/assets/maia`; this directory is the pinned source baseline and host test harness. The pretrained model is not included. The Android bridge remains experimental and has not been tested on a device.
To run the source-level regression checks:

```
node --test third_party/acas_maia/tools/doppelmaia/data.test.mjs third_party/acas_maia/tests/adapter.test.mjs
```

The first suite is copied unmodified from upstream. The second tests the upstream CPU adapter gradient against finite differences and tests legal objective generation. Neither suite tests real model inference, ONNX export, Android WebView, WebGPU or end-to-end training.

The upstream base network at this revision is `app/assets/engines/Maia3/model/maia3_simplified.onnx`, SHA-256 `405bf76c15727dad8728b352c06a8f3c1b80fb2760e8d666b32485c63d75b856`. It is not packaged or downloaded by this baseline. The separate WASM/ONNX and TensorFlow dependencies have their own licenses, and their provenance, inclusion and distribution obligations need to be handled in the Android integration.

An optional real CPU smoke test uses the pinned base model and the **matching upstream** `app/assets/engines/lc0/dist` directory, neither of which is checked in here:

```
mkdir -p third_party/acas_maia/tools/doppelmaia/runtime
ln -s /absolute/path/to/acas/app/assets/engines/lc0/dist third_party/acas_maia/tools/doppelmaia/runtime/dist
MAIA_MODEL_PATH=/absolute/path/to/acas/app/assets/engines/Maia3/model/maia3_simplified.onnx \
  node third_party/acas_maia/tests/real-adapter-smoke.mjs
```

The smoke test verifies the base model's SHA-256, performs a CPU gradient update on synthetic examples, exports an ONNX model, runs upstream's export verification, and checks legal white and black predictions using that exported graph. It intentionally reuses positions between the synthetic training and validation data, so its output says nothing about real-world accuracy. The model is not saved by the test.

## Android status and limitations

The app has an experimental local WebView Maia 3 adapter/full-transformer trainer, model selection and inference bridge. Android x86_64 emulator smoke tests cover Maia 3 base inference, a small CPU adapter train/save/predict run, and mock game collection with saved-data restore. Real file-picker use, quota pressure, full-transformer WebGPU, ARM memory consumption and lifecycle behavior have not been verified. The Android screen exposes imitation, opening, pawn-shape and personality goals, saved data import/export, and an experimental original Maia/Lc0 imitation path. It does not include Maia 2, Fusion or all upstream controls. It must not be described as a complete upstream port. CPU and WebGPU failures must be surfaced rather than silently switched. The Maia 3 model can be downloaded by explicit user action or imported and is checksum-verified; original Maia weights are bundled.

An optional test of the actual Android-packaged JS paths and CPU runtime is `MAIA_MODEL_PATH=/path/to/maia3_simplified.onnx node third_party/acas_maia/tests/android-assets-smoke.mjs`. Its in-memory IndexedDB stub and Node execution do not test Android WebView.

The Android worker base-model path can also be checked using `MAIA_MODEL_PATH=/path/to/maia3_simplified.onnx node third_party/acas_maia/tests/base-inference-smoke.mjs`. This Node smoke test is not an Android device test.
