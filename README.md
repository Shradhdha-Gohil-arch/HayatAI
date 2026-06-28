# HayatAI 🚨
**UAE's Premium On-Device AI Emergency First-Aid & Resuscitation Assistant**

HayatAI is a premium mobile application designed to guide you through critical emergency situations (CPR, choking, fainting, heat stroke) completely offline. By running Google's **Gemma 4** model directly on your device, it acts as a reliable emergency helper even when you have no cellular signal or internet connection.

---

## How to Get Started 📲

### 1. Install the App
Download the app installation package directly and install it on your Android device (ensure "Install from Unknown Sources" is enabled in settings):
- **👉 [HayatAI_Release_v1.0.apk](./HayatAI_Release_v1.0.apk)**

### 2. Load the Local Gemma 4 Model (2.58 GB)
To enable the offline AI helper, place the model file (`gemma-4-E2B-it.litertlm`) inside the app's sandboxed storage path:
1. Connect your Android device to your computer via USB.
2. Transfer/push the model file to the following path:
   ```bash
   adb push gemma-4-E2B-it.litertlm /sdcard/Android/data/com.aistudio.hayatai.eubxzk/files/
   ```
3. Set the file permissions to readable so the engine can access it:
   ```bash
   adb shell chmod 666 /sdcard/Android/data/com.aistudio.hayatai.eubxzk/files/gemma-4-E2B-it.litertlm
   ```
4. Open the **Settings Panel** (bottom sheet) inside the app and tap the **Reload icon** next to the status row. The indicator will turn green showing **"Local Gemma 4 Active"**.

---

## How to Use the App 💡
- **Emergency Slider:** Swipe the slider at the top of the chat to trigger an automatic call countdown to the rescue patrol.
- **Voice Help:** Tap the mic/voice button in the typing bar to speak your emergency naturally (hands-free).
- **Interactive Assistance:** Describe the emergency (e.g. "someone collapsed" or "choking"), ask questions like "why am I doing this?", and follow the helper's guidance.
- **Themes & Sound:** Open the settings panel to change the interface style (System, Gloomy Solar, Light) and configure voice options.
