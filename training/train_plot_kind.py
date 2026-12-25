#!/usr/bin/env python3
"""
Mouza Plot-Kind Offline TFLite Trainer (for Google Colab or PC)
================================================================
Trains a lightweight CNN to classify CS/RS mouza map plots into:
  0: plot       (সাধারণ জমি)
  1: pond       (পুকুর)
  2: pond_bank  (পুকুর পাড়)
  3: house      (বাড়ি/ভিটা)
  4: strip      (রাস্তা/খাল/সরু অংশ)

Matches Android contract in:
  app/src/main/java/com/mouza/vectorizer/ml/PlotKindRecognizer.kt
Input tensor : [1, 64, 64, 1] float32 (0.0 = white paper, 1.0 = dark ink)
Output tensor: [1, 5] float32 softmax probabilities

Usage (Colab / PC):
  pip install tensorflow pillow numpy scikit-learn
  python training/train_plot_kind.py --zip plot_training_data.zip --out app/src/main/assets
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

CLASSES = ["plot", "pond", "pond_bank", "house", "strip"]
PATCH_SIZE = 64
CONTEXT_PAD = 0.28


def load_dataset(root: Path):
    xs, ys = [], []
    for idx, cls_name in enumerate(CLASSES):
        cls_dir = root / cls_name
        if not cls_dir.is_dir():
            continue
        for p in sorted(cls_dir.glob("*.png")):
            try:
                img = Image.open(p).convert("L").resize((PATCH_SIZE, PATCH_SIZE), Image.BILINEAR)
                arr = np.asarray(img, dtype=np.float32) / 255.0
                # Android saves white background (255) with dark ink (0); model expects ink = 1.0
                ink = 1.0 - arr
                xs.append(ink[..., np.newaxis])
                ys.append(idx)
            except Exception as e:
                print(f"Skipping {p}: {e}")
    return np.array(xs, dtype=np.float32), np.array(ys, dtype=np.int32)


def build_model(num_classes: int) -> tf.keras.Model:
    data_aug = tf.keras.Sequential([
        tf.keras.layers.RandomFlip("horizontal_and_vertical"),
        tf.keras.layers.RandomRotation(0.25, fill_mode="constant", fill_value=0.0),
        tf.keras.layers.RandomZoom(0.10, fill_mode="constant", fill_value=0.0),
        tf.keras.layers.RandomContrast(0.15),
    ])
    inp = tf.keras.Input(shape=(PATCH_SIZE, PATCH_SIZE, 1))
    x = data_aug(inp)
    for filters in (24, 48, 96):
        x = tf.keras.layers.Conv2D(filters, 3, padding="same", use_bias=False)(x)
        x = tf.keras.layers.BatchNormalization()(x)
        x = tf.keras.layers.ReLU()(x)
        x = tf.keras.layers.MaxPooling2D()(x)
    x = tf.keras.layers.GlobalAveragePooling2D()(x)
    x = tf.keras.layers.Dropout(0.30)(x)
    x = tf.keras.layers.Dense(64, activation="relu")(x)
    out = tf.keras.layers.Dense(num_classes, activation="softmax")(x)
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

    tflite_path = out_dir / "plot_kind_cnn.tflite"
    tflite_path.write_bytes(tflite_bytes)

    meta = {
        "classes": CLASSES,
        "input_size": PATCH_SIZE,
        "context_pad": CONTEXT_PAD,
        "confirm_threshold": round(float(threshold), 3),
    }
    meta_path = out_dir / "plot_kind_meta.json"
    meta_path.write_text(json.dumps(meta, indent=2), encoding="utf-8")
    print(f"\nSaved: {tflite_path} ({len(tflite_bytes) / 1024:.1f} KB)")
    print(f"Saved: {meta_path}")


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--zip", type=str, default="plot_training_data.zip", help="Exported ZIP from app")
    parser.add_argument("--dir", type=str, default="", help="Or extracted plot_training_data folder")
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
        candidate = Path(tmp_ctx.name) / "plot_training_data"
        data_root = candidate if candidate.is_dir() else Path(tmp_ctx.name)

    X, y = load_dataset(data_root)
    print(f"Loaded {len(X)} patches from {data_root}")
    for i, c in enumerate(CLASSES):
        print(f"  {c:10s}: {(y == i).sum()}")
    if len(X) < 30:
        raise SystemExit("Need at least 30 labeled patches to train. Label more plots in the app first.")

    present = np.unique(y)
    strat = y if all((y == c).sum() >= 2 for c in present) else None
    X_train, X_val, y_train, y_val = train_test_split(X, y, test_size=0.2, random_state=42, stratify=strat)

    cw_vals = compute_class_weight("balanced", classes=np.unique(y_train), y=y_train)
    class_weight = {int(c): float(w) for c, w in zip(np.unique(y_train), cw_vals)}

    model = build_model(len(CLASSES))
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
    labels_present = sorted(set(y_val.tolist()) | set(preds.tolist()))
    print("\nValidation Report:")
    print(classification_report(
        y_val, preds,
        labels=labels_present,
        target_names=[CLASSES[i] for i in labels_present],
        zero_division=0,
    ))
    print("Confusion Matrix:\n", confusion_matrix(y_val, preds, labels=labels_present))

    export_tflite(model, Path(args.out), threshold=0.65)
    if tmp_ctx:
        tmp_ctx.cleanup()


if __name__ == "__main__":
    main()
