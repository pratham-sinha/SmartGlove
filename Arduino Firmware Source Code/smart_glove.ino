#include <SPI.h>
#include <SoftwareSerial.h>
#include <Adafruit_Sensor.h>
#include <Adafruit_ADXL345_U.h>

SoftwareSerial btSerial(2, 3);

Adafruit_ADXL345_Unified accel(13, 12, 11, 10, 12345);
int flexPins[5] = {A0, A1, A2, A3, A4};

float smoothFast[5];
float smoothSlow[5];
float velocity[5];
float output[5];

const float FAST_ALPHA   = 0.2;
const float SLOW_ALPHA   = 0.003;
const float VEL_ALPHA    = 0.3;
const float BEND_THRESH  = 0.4;
const float DECAY_RATE   = 0.92;

void setup() {
  Serial.begin(115200);
  btSerial.begin(38400);  // ★ CHANGED from 9600

  pinMode(10, OUTPUT);
  digitalWrite(10, HIGH);

  if (!accel.begin()) {
    Serial.println("ERR:ACCEL");
    while(1);
  }
  accel.setRange(ADXL345_RANGE_2_G);

  for (int i = 0; i < 10; i++)
    for (int j = 0; j < 5; j++) analogRead(flexPins[j]);
  delay(200);

  Serial.println(">>> Hold hand FLAT for 3 seconds...");
  delay(3000);

  for (int i = 0; i < 5; i++) {
    long sum = 0;
    for (int s = 0; s < 50; s++) { sum += analogRead(flexPins[i]); delay(10); }
    smoothFast[i] = sum / 50.0;
    smoothSlow[i] = smoothFast[i];
    velocity[i]   = 0;
    output[i]     = 0;
  }

  Serial.println("READY");
}

void loop() {
  for (int i = 0; i < 5; i++) {
    float raw = (analogRead(flexPins[i]) +
                 analogRead(flexPins[i]) +
                 analogRead(flexPins[i])) / 3.0;

    float prevFast = smoothFast[i];
    smoothFast[i] = FAST_ALPHA * raw + (1.0 - FAST_ALPHA) * smoothFast[i];
    smoothSlow[i] = SLOW_ALPHA * raw + (1.0 - SLOW_ALPHA) * smoothSlow[i];

    float rawVelocity = smoothFast[i] - prevFast;
    velocity[i] = VEL_ALPHA * rawVelocity + (1.0 - VEL_ALPHA) * velocity[i];

    float relPosition = smoothFast[i] - smoothSlow[i];
    if (relPosition < 0) relPosition = 0;

    float velBoost = (velocity[i] > BEND_THRESH) ? velocity[i] * 8.0 : 0;
    float raw_output = relPosition + velBoost;

    if (velocity[i] > BEND_THRESH) {
      output[i] = constrain(raw_output * 2.5, 0, 100);
    } else {
      output[i] *= DECAY_RATE;
      if (output[i] < 0.5) output[i] = 0;
    }
  }

  sensors_event_t event;
  accel.getEvent(&event);

  String line = "";
  for (int i = 0; i < 5; i++) {
    line += String(output[i], 1);
    line += ",";
  }
  line += String(event.acceleration.x, 3) + ",";
  line += String(event.acceleration.y, 3) + ",";
  line += String(event.acceleration.z, 3);

  Serial.println(line);
  btSerial.println(line);

  delay(40);
}
