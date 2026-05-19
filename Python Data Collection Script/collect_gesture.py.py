import serial
import csv
import time

ser = serial.Serial('COM6', 115200, timeout=1)

# replace with new set of gestures after collecting one set
GESTURES = [
    "call",
    "help",
    "think",
    "yes",
    "no",
]

SAMPLES_PER_GESTURE = 50
WINDOW_SIZE = 25  # 25 × 40ms = 1 second of data

def flush_serial():
    ser.reset_input_buffer()
    time.sleep(0.3)

def read_window():
    window = []
    while len(window) < WINDOW_SIZE:
        try:
            line = ser.readline().decode('utf-8').strip()
            if not line or (not line[0].isdigit() and line[0] != '-'):
                continue
            parts = line.split(',')
            if len(parts) != 8:
                continue
            vals = [float(x) for x in parts]
            window.append(vals)
        except (ValueError, UnicodeDecodeError):
            continue
    return window

def collect_gesture(gesture_name, num_samples):
    data = []
    print(f"\nGESTURE: {gesture_name.upper()}")

    for sample in range(num_samples):
        print(f"\n  Sample {sample+1}/{num_samples}")
        print(f"  Open hand flat. Waiting 8 seconds for recovery...")
        try:
            flush_serial()
            time.sleep(8)
            flush_serial()
        except serial.SerialException as e:
            print(f"  ✗ Serial error during recovery: {e}")
            return data

        print(f"  GET READY...")
        time.sleep(1)
        print(f"  Make gesture NOW!")

        # ── Wait for signal to spike above threshold ──────────
        # Don't start capturing until we actually detect movement
        print(f"  Waiting for sensor response...")
        trigger_timeout = time.time() + 5  # wait max 5 seconds for gesture
        triggered = False

        while time.time() < trigger_timeout:
            try:
                line = ser.readline().decode('utf-8').strip()
                if not line or (not line[0].isdigit() and line[0] != '-'):
                    continue
                parts = line.split(',')
                if len(parts) != 8:
                    continue
                vals = [float(x) for x in parts]
                flex_max = max(vals[:5])

                if flex_max > 5.0:  # sensor detected a bend
                    triggered = True
                    print(f"  ✓ Gesture detected! (peak={flex_max:.1f}) Capturing...")
                    # Store this triggering frame as first frame
                    window = [vals]
                    break
            except (ValueError, UnicodeDecodeError):
                continue
            except serial.SerialException as e:
                print(f"  ✗ Serial error during trigger detection: {e}")
                return data

        if not triggered:
            print(f"  ✗ No gesture detected - skipping sample")
            continue

        # ── Now capture remaining frames immediately ─────────
        try:
            while len(window) < WINDOW_SIZE:
                try:
                    line = ser.readline().decode('utf-8').strip()
                    if not line or (not line[0].isdigit() and line[0] != '-'):
                        continue
                    parts = line.split(',')
                    if len(parts) != 8:
                        continue
                    vals = [float(x) for x in parts]
                    window.append(vals)
                except (ValueError, UnicodeDecodeError):
                    continue
        except serial.SerialException as e:
            print(f"  ✗ Serial error during capture: {e}")
            return data

        avgs = [sum(window[t][i] for t in range(WINDOW_SIZE)) / WINDOW_SIZE for i in range(5)]
        print(f"  Sensor avgs: F0={avgs[0]:.1f} F1={avgs[1]:.1f} F2={avgs[2]:.1f} F3={avgs[3]:.1f} F4={avgs[4]:.1f}")

        data.append((gesture_name, window))
        print(f"  ✓ Saved")

    return data

# ── Main collection loop ────────────────────────────────────────
all_data = []

# Wait for Arduino to boot and calibrate
print("Waiting for Arduino to finish baseline calibration...")
time.sleep(8)
flush_serial()

try:
    for gesture in GESTURES:
        input(f"\nPress ENTER when ready to start collecting '{gesture}'...")
        samples = collect_gesture(gesture, SAMPLES_PER_GESTURE)
        all_data.append(samples)
        print(f"\n✓ Finished {gesture}")
        time.sleep(2)
except serial.SerialException as e:
    print(f"\n✗ SERIAL ERROR: {e}")
    print(f"Collected data for {len([g for g in all_data if g])} gestures. Saving...")

# Save
try:
    with open('gesture_data.csv', 'w', newline='') as f:
        writer = csv.writer(f)
        header = ['label']
        for t in range(WINDOW_SIZE):
            for s in ['f0','f1','f2','f3','f4','ax','ay','az']:
                header.append(f'{s}_t{t}')
        writer.writerow(header)

        for gesture_samples in all_data:
            for label, window in gesture_samples:
                row = [label]
                for frame in window:
                    row.extend(frame)
                writer.writerow(row)

    print("\n✓ Saved to gesture_data.csv")
except Exception as e:
    print(f"\n✗ Error saving CSV: {e}")
finally:
    ser.close()