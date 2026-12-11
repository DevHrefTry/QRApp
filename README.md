# QRApp

QRApp is an Android app for scanning QR codes and creating new QR codes from text or links. It provides a simple interface with separate **Scan** and **Create** screens.

## Features

### Scan QR codes

- Scan QR codes using the camera preview.
- Use the image-picker shortcut to choose an image from your device.
- Toggle the camera flashlight when you need more light.

### Create QR codes

- Generate a QR code from text or a link.
- Enter up to 1,000 characters.
- Save the generated QR code to your device.
- Share the generated QR code with other apps.

## Download and install

A release APK is available in the repository:

**[Download QRApp APK](app/release/app-release.apk)**

1. Download `app-release.apk` to your Android device.
2. Open the downloaded APK.
3. Follow Android's installation prompts. Depending on your device settings, you may need to allow your browser or file manager to install apps from that source.
4. Open **QRApp** after installation.

Only install APK files from sources you trust.

## How to use

### Scan

1. Open QRApp and select **Scan**.
2. Grant camera permission when Android asks for it.
3. Point the camera at a QR code.
4. Use the flashlight control when lighting is poor, or try the image-picker shortcut to select an image.

### Create

1. Select **Create**.
2. Enter the text or link you want to encode.
3. The QR code is displayed on the screen.
4. Select **Save** to save it, or **Share** to send it to another app.

## Release files

The `app/release/` directory contains the following release artifacts:

| File | Description |
| --- | --- |
| `app-release.apk` | Installable Android application package. |
| `mapping.txt` | Mapping file included with the release. |
| `output-metadata.json` | Release output metadata. |

## Notes

- Camera access is required for live QR scanning.
- Be careful when opening links encoded in QR codes, especially when the code comes from an unknown source.
