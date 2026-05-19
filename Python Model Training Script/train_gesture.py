"""
train_gesture.py
================
Trains a Random Forest classifier on gesture glove CSV data.

CSV format: 201 columns
  label, f0_t0..az_t24  (25 timesteps × 8 channels)

Features extracted per channel (8 channels × 7 features = 56 total):
  mean, std, max, min, range, mean_velocity, total_movement
"""

import pandas as pd
import numpy as np
import joblib
import json
from pathlib import Path
from sklearn.ensemble import RandomForestClassifier
from sklearn.model_selection import train_test_split, cross_val_score, StratifiedKFold
from sklearn.preprocessing import LabelEncoder
from sklearn.metrics import classification_report, confusion_matrix
import warnings
warnings.filterwarnings("ignore")

# ── Config ─────────────────────────────────────────────────────
DATA_FILE   = "gesture_data.csv"   # change to your CSV path
MODEL_OUT   = "gesture_model.pkl"
META_OUT    = "gesture_meta.json"

CHANNELS    = ["f0","f1","f2","f3","f4","ax","ay","az"]
N_TIMESTEPS = 25
N_TREES     = 300
RANDOM_SEED = 42
# ───────────────────────────────────────────────────────────────


def extract_features(row: pd.Series) -> np.ndarray:
    """
    Compute 7 statistical features per channel → 56-D feature vector.
    Designed to be fast enough for real-time inference too.
    """
    feats = []
    for ch in CHANNELS:
        # Pull the time-series for this channel
        ts = np.array([row[f"{ch}_t{t}"] for t in range(N_TIMESTEPS)], dtype=float)

        mean_v    = ts.mean()
        std_v     = ts.std()
        max_v     = ts.max()
        min_v     = ts.min()
        range_v   = max_v - min_v

        # Velocity: frame-to-frame differences
        diff      = np.diff(ts)          # length 24
        mean_vel  = diff.mean()          # average rate of change
        total_mov = np.abs(diff).sum()   # total absolute movement

        feats.extend([mean_v, std_v, max_v, min_v, range_v, mean_vel, total_mov])

    return np.array(feats)


def feature_names() -> list[str]:
    stats = ["mean","std","max","min","range","mean_vel","total_mov"]
    return [f"{ch}_{s}" for ch in CHANNELS for s in stats]


def load_and_extract(csv_path: str):
    print(f"Loading {csv_path} ...")
    df = pd.read_csv(csv_path)
    print(f"  Rows: {len(df)}   Labels: {df['label'].value_counts().to_dict()}")

    # Build expected column list and verify
    expected_cols = ["label"]
    for t in range(N_TIMESTEPS):
        for ch in CHANNELS:
            expected_cols.append(f"{ch}_t{t}")
    missing = [c for c in expected_cols if c not in df.columns]
    if missing:
        raise ValueError(f"CSV missing columns: {missing[:10]}...")

    print("Extracting features ...")
    X = np.vstack([extract_features(row) for _, row in df.iterrows()])
    y = df["label"].values
    print(f"  Feature matrix: {X.shape}")
    return X, y


def train(csv_path: str = DATA_FILE):
    X, y = load_and_extract(csv_path)

    # Encode labels
    le = LabelEncoder()
    y_enc = le.fit_transform(y)
    classes = le.classes_.tolist()
    print(f"  Classes ({len(classes)}): {classes}")

    # Train / test split
    X_train, X_test, y_train, y_test = train_test_split(
        X, y_enc, test_size=0.2, random_state=RANDOM_SEED, stratify=y_enc
    )

    # ── Cross-validation first ──────────────────────────────────
    print("\nRunning 5-fold cross-validation ...")
    rf_cv = RandomForestClassifier(
        n_estimators=N_TREES,
        max_depth=None,
        min_samples_leaf=2,
        n_jobs=-1,
        random_state=RANDOM_SEED
    )
    cv = StratifiedKFold(n_splits=5, shuffle=True, random_state=RANDOM_SEED)
    cv_scores = cross_val_score(rf_cv, X, y_enc, cv=cv, scoring="accuracy")
    print(f"  CV accuracy: {cv_scores.mean():.3f} ± {cv_scores.std():.3f}")

    # ── Final model on full train split ────────────────────────
    print("\nTraining final model ...")
    rf = RandomForestClassifier(
        n_estimators=N_TREES,
        max_depth=None,
        min_samples_leaf=2,
        n_jobs=-1,
        random_state=RANDOM_SEED
    )
    rf.fit(X_train, y_train)

    # ── Evaluation ─────────────────────────────────────────────
    y_pred = rf.predict(X_test)
    acc = (y_pred == y_test).mean()
    print(f"\nTest accuracy: {acc:.3f}  ({int(acc*len(y_test))}/{len(y_test)} correct)")
    print("\nClassification report:")
    print(classification_report(y_test, y_pred, target_names=classes))

    print("Confusion matrix:")
    cm = confusion_matrix(y_test, y_pred)
    header = "        " + "  ".join(f"{c[:5]:>5}" for c in classes)
    print(header)
    for i, row in enumerate(cm):
        print(f"  {classes[i][:5]:>5}  " + "  ".join(f"{v:5d}" for v in row))

    # ── Feature importance top-10 ───────────────────────────────
    importances = rf.feature_importances_
    feat_names  = feature_names()
    top10_idx   = np.argsort(importances)[::-1][:10]
    print("\nTop-10 feature importances:")
    for idx in top10_idx:
        print(f"  {feat_names[idx]:25s}  {importances[idx]:.4f}")

    # ── Save model + metadata ───────────────────────────────────
    joblib.dump(rf, MODEL_OUT)
    meta = {
        "classes": classes,
        "n_features": X.shape[1],
        "feature_names": feat_names,
        "channels": CHANNELS,
        "n_timesteps": N_TIMESTEPS,
        "cv_mean": float(cv_scores.mean()),
        "cv_std": float(cv_scores.std()),
        "test_accuracy": float(acc),
    }
    with open(META_OUT, "w") as f:
        json.dump(meta, f, indent=2)

    print(f"\nSaved: {MODEL_OUT}  {META_OUT}")
    return rf, le, meta


if __name__ == "__main__":
    import sys
    csv = sys.argv[1] if len(sys.argv) > 1 else DATA_FILE
    train(csv)
