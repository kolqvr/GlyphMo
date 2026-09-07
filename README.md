# Glyph Mo

**Glyph Mo** is an application to control Glyph Matrix designed exclusively for the **Nothing Phone (4a) Pro**. It allows you to harness the full power of the 13x13 LED matrix on the back of your device through custom animations, music synchronization, and intelligent notification rules.

## ❔ (good to know)
It's a personal use fork I made for myself. It's merely a toy, I can't guarantee it working correctly on your device or it working at all. It was tested on my newly bought Nothing Phone (4a) pro and the apk compiled on my __fedora machine__. Everything should work but the custom music visualization, it won't work as expected due to all APIs and other complication so my decision was to just leave it as is. It's made to be beside the original app because who knows how many bugs are there compared to the original app. Also there's some things removed.

You can Download compiled APK from [Releases](https://github.com/kolqvr/GlyphMo/releases/download/v1.1/app-debug.apk)

## Screenshots

<p align="center">
  <img src="https://github.com/user-attachments/assets/066ab769-42e5-4b3e-a2c6-71a5a69f31df" width="22%" />
  <img src="https://github.com/user-attachments/assets/95c1dd2f-74c4-45a3-9904-fbaf656bd0ae" width="22%" />
  <img src="https://github.com/user-attachments/assets/2daafe53-0547-4fe8-96e1-0674a9f4e018" width="22%" />
  <img src="https://github.com/user-attachments/assets/c310eec0-eff8-404c-8b12-bcd16c094bee" width="22%" />
</p>

---

## What I added compared to original project

### Live Animations
- **Animations:** Previous animations were removed for fun, and new added like snowflakes, rain and orbit. There's will also appear your custom animations at the bottom.


### Modules
- **Music Visualizer (Music Sync):**
  - **Oscilloscope:** it was impossible to implement real one with x and y for audio channels so it's just a line responding to music basically.
  - **Spectrum Bars:** Same as the original `Bars` option.
  - **Beat Ripple:** Just circles going from the center by beat.

- **Fluid Sim (Flip):**
  - A fun toy you can play with, it simulates fluid and you can change things like: 
  - **Resolution:** Grid size or whatever.
  - **Speed:** This is how fast the simulation is.
  - **Update Rate:** This option is just how fast you'd like to render it on glyph matrix, on lower setting it breaks the simulation just for fun, yeah.

- **Advanced Tuning:** Adjust things to your liking

### Custom Visualizations
- **I don't recommend using it**, but
- **You can choose your custom music visuals** or something, also the speed __(for some reason the maximum speed for audio API was divided by two, who knows why, I surely don't).__ Slow is basically your api/2 and fast is just the maximum speed your device allows, should be the same for this specific device.

### Create
- **New animation:** here you can create your animations, figure it out yourself how to do it lol  
- **Customizable Parameters:** You can set the specific **Duration** and **Brightness** (0-255) for each animations I think.
- **Background Service:** Should work when the app is closed or device locked (sometimes).
- **Don't blame me:** If something doesn't work, even if should but it doesn't you have to rewrite the code, I don't wanna. It can break with any updates maybe.

- Oh I also renamed the pkg name so you can have the original and this app at the same time for some reason. I think that's all
---

## Hardware Requirements
- **Target Device:** Nothing Phone (4a) Pro
- **Hardware:** 13x13 LED Glyph Matrix, idk why he said 25. I think it's said 13 by 13 matrix in api but whatever.
- **Compatibility:** This app will **not** work on other Nothing devices (Phone 1, 2, or 2a) due to specific matrix hardware requirements. Yeah, who would have guessed.

---

## Getting Started
1. **Install the apk:** what it said
2. **Grant Permissions:** The app should ask for permissions itself when needed and you accept, if you rejected go to app settings and grant *Notification Access* (for notifications and Glyph Rules) and *Audio Record* for Music Sync.

## Building (if you don't trust me or want to modify code)
This one is for linux, if you have something else well gl ig
1. I think it was uuh check if the android sdk and other stuff are defined. find sdk here (linux) https://developer.android.com/studio#command-line-tools-only
   ```bash
   export PATH=$ANDROID_SDK_ROOT/platform-tools:$ANDROID_SDK_ROOT/cmdline-tools/latest/bin:$PATH
   export ANDROID_HOME=$ANDROID_SDK_ROOT
   export ANDROID_SDK_ROOT=/{your env working folder}
   ```
3. install all required things and accept licences. `sdkmanager "platform-tools"`... and etc. `yes | sdkmanager --licenses`
4. Go to the directory which has `gradlew` file 
5. Then chmod it like this: `chmod +x gradlew`
6. Start compiling with `./gradlew clean assembleDebug --no-daemon` (debug app) 

---

## ⚖️ License
This project is licensed under the **MIT License**. See the [LICENSE](LICENSE) file for details.

---

*Created for the Nothing community.*
