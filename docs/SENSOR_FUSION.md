# Sensor fusion and gaze calibration

## Android sensor path

`SensorFusionController` samples the game rotation vector (rotation vector fallback),
gyroscope, accelerometer, linear-acceleration, ambient-light and proximity sensors while the Test screen
is active. It unregisters on disposal. Raw sensor samples are held in memory only;
they are not written to the decision log.

The game rotation vector avoids magnetic-heading disturbances. Rotation/orientation
is retained for diagnostics and future camera/world-frame calibration. In the current
attention decision, gyro and linear-acceleration motion gates reset an unfinished
dwell window; low ambient light and near-proximity conditions reduce evidence
confidence. Sensors never independently classify a person as looking at the screen.

## Head/eye fusion

`HeadGazeFusionEngine` combines signed normalized head-yaw proxy and iris offsets.
An opposing eye deviation can compensate for a turned head and create a SIDE
candidate. Eyelid aperture is a visibility-quality term only. Direct gaze requires
500 ms; side gaze requires 550 ms plus at least three observations.

Important limitation: the present head-yaw and iris offsets are image-relative
landmark proxies. They are not calibrated angles or a metric 3D gaze ray.
`GazeCalibrationEngine` fits an affine per-device mapping from at least eight
consented target samples and rejects singular or high-residual fits. The Test screen includes a nine-target calibration flow. The profile is held in
memory for that active Test session; leaving/reopening the screen requires a new
calibration. Revalidate after camera/display geometry changes.

## Python SensorScope

The CLI accepts CSV recordings captured by a diagnostic build or another SensorEvent
logger. The current Android path keeps sensor samples in memory and does not
automatically export raw streams. CSV columns:

```text
timestamp_ms,gyro_x,gyro_y,gyro_z,accel_x,accel_y,accel_z,linear_accel_x,linear_accel_y,linear_accel_z,ambient_lux,proximity_cm
```

Add `camera_timestamp_ms` to measure sample age relative to a camera frame.
Run:

```bash
python3 tools/sensor_fusion_lab.py sensor_samples.csv
python3 -m unittest discover -s tools/tests -v
```

The tool reports derived angular/linear motion, freshness, motion state and the
same conservative quality multiplier used by Android. It is a diagnostics aid,
not a gaze-accuracy benchmark.
