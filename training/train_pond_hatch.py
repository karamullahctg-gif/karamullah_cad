#!/usr/bin/env python3
"""
Mouza Pond-Bank Hatch (64x32 Edge-Strip) Offline TFLite Trainer (Colab / PC)
============================================================================
Trains a compact binary CNN to detect uniform pond-bank hatch ticks on rotated
64x32 edge strips extracted along each plot edge:
  0: no_hatch  (সাধারণ আইল / ফাঁকা বাহু)
  1: hatch     (পুকুর পাড়ের হ্যাচ দাগযুক্ত বাহু)

Matches Android contract in:
  app/src/main/java/com/mouza/vectorizer/ml/PondHatchRecognizer.kt
Input tensor : [1, 32, 64, 1] float32 (H=32, W=64; 0.0 = white paper, 1.0 = dark ink)
Output tensor: [1, 2] float32 softmax probabilities ([no_hatch, hatch])

Usage (Colab / PC):
  pip install tensorflow pillow numpy scikit-learn
  python training/train_pond_hatch.py --zip pond_hatch_data.zip --out app/src/main/assets
"""

import argparse
import json
import tempfile
import zipfile
from pathlib import Path

import numpy as np
from PIL import Image
import tensorflow as tf
from sklearn.metrics import classification_report, confusion_matrix
from sklearn.model_selection import train_test_split
from sklearn.utils.class_weight import compute_class_weight

CLASSES = ["no_hatch", "hatch"]
STRIP_W = 64
STRIP_H = 32


def load_dataset(root: Path):
    xs, ys = [], []
    for idx, cls_name in enumerate(CLASSES):
        cls_dir = root / cls_name
        if not cls_dir.is_dir():
            continue
        for p in sorted(cls_dir.glob("*.png")):
            try:
                img = Image.open(p).convert("L").resize((STRIP_W, STRIP_H), Image.BILINEAR)
                arr = np.asarray(img, dtype=np.float32) / 255.0
                # Android saves white paper (255) with dark ink (0); model expects ink = 1.0
                ink = 1.0 - arr
                xs.append(ink[..., np.newaxis])
                ys.append(idx)
            except Exception as e:
                print(f"Skipping {p}: {e}")
    return np.array(xs, dtype=np.float32), np.array(ys, dtype=np.int32)


def build_model() -> tf.keras.Model:
    # Keep ONLY horizontal flip (never vertical) so outer boundary stays on top
    # and inward pond-bank hatch ticks always project downward.
    data_aug = tf.keras.Sequential([
        tf.keras.layers.RandomFlip("horizontal"),
        tf.keras.layers.RandomTranslation(height_factor=0.06, width_factor=0.10, fill_mode="nearest"),
        tf.keras.layers.RandomContrast(0.20),
    ])
    inp = tf.keras.Input(shape=(STRIP_H, STRIP_W, 1))
    x = data_aug(inp)
    for filters in (16, 32, 64):
        x = tf.keras.layers.Conv2D(filters, (3, 3), padding="same", use_bias=False)(x)
        x = tf.keras.layers.BatchNormalization()(x)
        x = tf.keras.layers.ReLU()(x)
        x = tf.keras.layers.MaxPooling2D(pool_size=(2, 2))(x)
    x = tf.keras.layers.GlobalAveragePooling2D()(x)
    x = tf.keras.layers.Dropout(0.30)(x)
    x = tf.keras.layers.Dense(32, activation="relu")(x)
    out = tf.keras.layers.Dense(len(CLASSES), activation="softmax")(x)
    model = tf.keras.Model(inp, out)
    model.compile(
        optimizer=tf.keras.optimizers.Adam(1e-3),
        loss="sparse_categorical_crossentropy",
        metrics=["accuracy"],
    )
    return model


def export_tflite(model: tf.keras.Model, out_dir: Path, threshold: float):
    out_dir.mkdir(parents=True, exist_ok=True)
    converter = tf.lite.TFLiteConverter.from_keras_model(model)
    converter.optimizations = [tf.lite.Optimize.DEFAULT]
    tflite_bytes = converter.convert()

    tflite_path = out_dir / "pond_hatch_cnn.tflite"
    tflite_path.write_bytes(tflite_bytes)

    meta = {
        "classes": CLASSES,
        "strip_width": STRIP_W,
        "strip_height": STRIP_H,
        "confirm_threshold": round(float(threshold), 3),
    }
    meta_path = out_dir / "pond_hatch_meta.json"
    meta_path.write_text(json.dumps(meta, indent=2), encoding="utf-8")
    print(f"\nSaved: {tflite_path} ({len(tflite_bytes) / 1024:.1f} KB)")
    print(f"Saved: {meta_path}")


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--zip", type=str, default="pond_hatch_data.zip", help="Exported ZIP from app")
    parser.add_argument("--dir", type=str, default="", help="Or extracted pond_hatch_data folder")
    parser.add_argument("--out", type=str, default="out_assets", help="Output folder for .tflite and meta.json")
    parser.add_argument("--epochs", type=int, default=45)
    parser.add_argument("--batch", type=int, default=32)
    args = parser.parse_args()

    tmp_ctx = None
    if args.dir:
        data_root = Path(args.dir)
    else:
        tmp_ctx = tempfile.TemporaryDirectory()
        with zipfile.ZipFile(args.zip, "r") as z:
            z.extractall(tmp_ctx.name)
        candidate = Path(tmp_ctx.name) / "pond_hatch_data"
        data_root = candidate if candidate.is_dir() else Path(tmp_ctx.name)

    X, y = load_dataset(data_root)
    print(f"Loaded {len(X)} edge strips from {data_root}")
    for i, c in enumerate(CLASSES):
        print(f"  {c:10s}: {(y == i).sum()}")
    if len(X) < 30 or len(np.unique(y)) < 2:
        raise SystemExit("Need at least 30 strips covering both 'no_hatch' and 'hatch' classes.")

    X_train, X_val, y_train, y_val = train_test_split(X, y, test_size=0.2, random_state=42, stratify=y)
    cw_vals = compute_class_weight("balanced", classes=np.unique(y_train), y=y_train)
    class_weight = {int(c): float(w) for c, w in zip(np.unique(y_train), cw_vals)}

    model = build_model()
    callbacks = [
        tf.keras.callbacks.EarlyStopping(patience=8, restore_best_weights=True, monitor="val_loss"),
        tf.keras.callbacks.ReduceLROnPlateau(factor=0.5, patience=4, monitor="val_loss"),
    ]
    model.fit(
        X_train, y_train,
        validation_data=(X_val, y_val),
        epochs=args.epochs,
        batch_size=args.batch,
        class_weight=class_weight,
        callbacks=callbacks,
        verbose=2,
    )

    probs = model.predict(X_val, verbose=0)
    preds = np.argmax(probs, axis=1)
    print("\nValidation Report:")
    print(classification_report(y_val, preds, target_names=CLASSES, zero_division=0))
    print("Confusion Matrix:\n", confusion_matrix(y_val, preds))

    export_tflite(model, Path(args.out), threshold=0.62)
    if tmp_ctx:
        tmp_ctx.cleanup()


if __name__ == "__main__":
    main()
