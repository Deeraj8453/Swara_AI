# Wake Word Model Instructions

Swara AI uses a custom-trained `.tflite` model for offline wake word detection. The current model in `src/main/assets/wake_word.tflite` is a placeholder.

## How to Train Your Custom Wake Word

We recommend using [OpenWakeWord](https://github.com/dscripka/openWakeWord) for generating highly accurate, low-latency wake word models without requiring massive datasets.

### 1. Setup OpenWakeWord

Install Python 3.8+ and clone the repository:

```bash
git clone https://github.com/dscripka/openWakeWord.git
cd openWakeWord
pip install -e .
```

### 2. Generate Synthetic Data

OpenWakeWord allows you to train a model using synthetic text-to-speech data.

Create a script `train.py`:

```python
import openwakeword
from openwakeword.train import train_model

# The exact phrase you want to use (e.g. "Hey Swara")
wakeword_phrase = "hey swara"

# This trains an initial model and saves it as .onnx
train_model(
    wakeword_phrase,
    steps=10000,           # Number of training steps
    output_dir="./models",
    use_synthetic=True     # Generates varied TTS voices for the phrase
)
```

Run the script. This will output an ONNX model (e.g., `hey_swara.onnx`).

### 3. Convert to TFLite (INT8)

Android requires TensorFlow Lite. You must convert the ONNX model to a TFLite model, preferably quantized to INT8 for minimal battery drain.

Use the ONNX-to-TF-to-TFLite pipeline (using `onnx-tf` and TensorFlow).

```python
import tensorflow as tf
from onnx_tf.backend import prepare
import onnx

# 1. ONNX to TF SavedModel
onnx_model = onnx.load("./models/hey_swara.onnx")
tf_rep = prepare(onnx_model)
tf_rep.export_graph("./models/hey_swara_tf")

# 2. TF SavedModel to TFLite INT8
converter = tf.lite.TFLiteConverter.from_saved_model("./models/hey_swara_tf")
converter.optimizations = [tf.lite.Optimize.DEFAULT]

tflite_quant_model = converter.convert()

with open("wake_word.tflite", "wb") as f:
    f.write(tflite_quant_model)
```

### 4. Deploy to Swara

1. Copy the resulting `wake_word.tflite` file.
2. Replace `android/app/src/main/assets/wake_word.tflite` with your new model.
3. Clean and rebuild the Android project.

### Audio Specifications
The `WakeWordDetector` in Swara expects the following input format matching the model:
- Sample Rate: `16000 Hz`
- Channels: `1 (Mono)`
- Encoding: `PCM 16-bit`
- Audio frames are converted to Mel-frequency cepstral coefficients (MFCCs) before inference.
