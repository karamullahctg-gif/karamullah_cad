#!/usr/bin/env python3
"""
Synthetic Dataset Generator & Trainer for Mouza Pond-Bank Hatch Classifier
Creates synthetic edge strips matching the 64x32 spec:
  - top boundary line (outer plot edge)
  - no_hatch: plain boundary line / blank paper
  - hatch: boundary line with downward perpendicular tick marks (pond-bank hatch pattern)
"""

import os
import shutil
import zipfile
import numpy as np
from PIL import Image, ImageDraw
import subprocess
import sys

def create_synthetic_dataset(output_dir="pond_hatch_data", count_per_class=120):
    os.makedirs(os.path.join(output_dir, "no_hatch"), exist_ok=True)
    os.makedirs(os.path.join(output_dir, "hatch"), exist_ok=True)

    np.random.seed(42)

    # Generate no_hatch images (plain edge / clean boundary)
    for i in range(count_per_class):
        img = Image.new("L", (64, 32), color=255) # white paper
        draw = ImageDraw.Draw(img)

        # Outer boundary line at top (y = 2..6)
        line_y = np.random.randint(2, 6)
        stroke_w = np.random.randint(1, 3)
        draw.line([(0, line_y), (63, line_y)], fill=0, width=stroke_w)

        # Add light random paper noise
        arr = np.array(img, dtype=np.uint8)
        noise = np.random.randint(0, 15, size=arr.shape, dtype=np.uint8)
        arr = np.clip(arr.astype(np.int16) - noise, 0, 255).astype(np.uint8)

        res_img = Image.fromarray(arr)
        res_img.save(os.path.join(output_dir, "no_hatch", f"no_hatch_{i:04d}.png"))

    # Generate hatch images (boundary line + downward perpendicular ticks)
    for i in range(count_per_class):
        img = Image.new("L", (64, 32), color=255) # white paper
        draw = ImageDraw.Draw(img)

        # Outer boundary line at top (y = 2..6)
        line_y = np.random.randint(2, 6)
        stroke_w = np.random.randint(1, 3)
        draw.line([(0, line_y), (63, line_y)], fill=0, width=stroke_w)

        # Draw perpendicular downward hatch ticks
        spacing = np.random.randint(4, 9)
        tick_len = np.random.randint(8, 18)
        tick_w = np.random.randint(1, 3)

        start_x = np.random.randint(2, 6)
        for x in range(start_x, 62, spacing):
            y_end = min(31, line_y + tick_len)
            draw.line([(x, line_y), (x, y_end)], fill=0, width=tick_w)

        # Add light random paper noise
        arr = np.array(img, dtype=np.uint8)
        noise = np.random.randint(0, 15, size=arr.shape, dtype=np.uint8)
        arr = np.clip(arr.astype(np.int16) - noise, 0, 255).astype(np.uint8)

        res_img = Image.fromarray(arr)
        res_img.save(os.path.join(output_dir, "hatch", f"hatch_{i:04d}.png"))

    zip_path = "pond_hatch_data.zip"
    with zipfile.ZipFile(zip_path, "w", zipfile.ZIP_DEFLATED) as z:
        for root_folder, dirs, files in os.walk(output_dir):
            for file in files:
                full_path = os.path.join(root_folder, file)
                rel_path = os.path.relpath(full_path, os.path.dirname(output_dir))
                z.write(full_path, rel_path)

    print(f"Generated {count_per_class * 2} synthetic samples in {zip_path}")
    return zip_path

if __name__ == "__main__":
    zip_file = create_synthetic_dataset()
    print("Synthetic dataset created. Starting model training...")
