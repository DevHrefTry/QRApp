QR app (Java) – how to add it to your Android Studio project
One screen, two parts: Scan (camera, or a picture from the gallery) and Create (text -> QR code, Save as PNG, Share). Phones in portrait switch between the parts with the buttons at the top. Tablets and phones in landscape (600dp and wider) show both parts side by side. Material 3 design, light and dark mode. Texts in English and Czech: the app follows the phone's language (Czech phones get values-cs, all other languages get English from values). Minimum Android 7.0 (API 24), because CameraX 1.7.0 needs it.

1. Gradle
Open build.gradle.kts (Module :app) and paste the lines from build-gradle-dependencies.txt into the dependencies { } block. Set minSdk = 24. Click Sync Now.

2. Resource files and manifest
qr-app-files.zip contains a folder qr-app-files with AndroidManifest.xml and res. Copy those two into your project's app/src/main folder, merging folders:

Windows: extract the zip, open the folder that contains AndroidManifest.xml and res, press Ctrl+A, Ctrl+C, open <your project>\app\src\main, press Ctrl+V and choose Replace the files in the destination.
Mac: extract the zip into Downloads, then in Terminal (change the project path): ditto ~/Downloads/qr-app-files ~/AndroidStudioProjects/YourProject/app/src/main (Finder would replace whole folders, ditto merges them.)
Replaced files: AndroidManifest.xml, res/layout/activity_main.xml. Everything else is new.

Launcher icon
The zip includes a QR launcher icon (ic_launcher_qr, adaptive with a themed-icon layer for Android 13+, plus PNGs for older launchers). The manifest uses it. Your old ic_launcher files stay in the project, unused.

3. MainActivity
Open your MainActivity.java, keep its first line (package ...;), replace everything below it with MainActivity.java from here (without its first line). If a MainActivity.kt still exists, delete it.

4. Run
Press Run. Use a real phone for scanning (the emulator camera is only a simulation).

Known build errors and fixes
<adaptive-icon> elements require a sdk version of at least 26: rename res/mipmap-anydpi to res/mipmap-anydpi-v26 (switch the Project panel to the "Project" view first).
minSdkVersion 23 cannot be smaller than version 24 declared in library [androidx.camera:camera-video:1.7.0]: set minSdk = 24.
Cannot attach type annotations ... class file for androidx.concurrent.futures.CallbackToFutureAdapter not found: add compileOnly("androidx.concurrent:concurrent-futures:1.1.0"). Java compilers from JDK 22 on need this class while compiling, but CameraX/AndroidX only ship it for run time.
