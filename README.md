# QRApp

QRApp is an Android application for scanning QR codes and barcodes, and creating QR codes and barcodes from text, links, and structured information. The app provides four main modes: **Scan QR**, **Create QR**, **Scan barcode**, and **Create barcode**.

## Features

### Scan QR codes

- Scan QR codes using the live camera preview.
- Choose an image from your device to scan a QR code from a saved picture.
- Turn on the camera flashlight when more light is needed.

### Create QR codes

QRApp supports regular QR codes as well as dedicated formats for common kinds of information. Choose a type from the searchable **QR code type** selector and fill in the fields for that format. The QR code preview is generated automatically as you complete the information.

The available QR code types shown in the app include:

| QR code type | What it is for |
| --- | --- |
| Text | Plain text content. |
| Website link | A website URL. |
| Wi-Fi network | Wi-Fi network information. |
| Contact (vCard) | A contact card in vCard format. |
| Contact, compact (MeCard) | A contact card in compact MeCard format. |
| Phone call | A phone number to call. |
| SMS message | An SMS message. |
| E-mail | An email address and message details. |
| Location (GPS) | A geographic location. |
| Calendar event | Calendar event information. |
| WhatsApp chat | A WhatsApp chat destination. |
| Telegram | A Telegram destination. |
| Instagram profile | An Instagram profile. |

- Save the generated QR code to your device.
- Share the generated QR code with other apps.
- The Text input displays a 1,000-character limit.

### History

QRApp includes a **History** screen for reviewing previously scanned and generated codes.

- View scanned codes and created codes in separate **Scanned** and **Created** tabs.
- See the saved content and code details for each history entry, including its type and available metadata.
- See when an item was recorded, including its date and time.
- Delete an individual entry using its delete control.

The tab labels show the number of items in each list.

### Scan barcodes

- Scan barcodes using the live camera preview.
- Point the camera at a barcode with its bars upright, as indicated on the scanner screen.

### Create barcodes

Choose a format from the **Barcode type** selector, enter the content, and the barcode preview appears automatically.

The barcode formats shown in the app include:

- Code 128
- EAN-13
- EAN-8
- UPC-A
- UPC-E
- Code 39
- Code 93
- Codabar
- ITF
- Data Matrix
- Aztec
- PDF417

The Code 128 screen displays input guidance for letters without accents, digits, and symbols, with a limit of up to 80 characters. Input requirements may vary by barcode format.

- Save the generated barcode to your device.
- Share the generated barcode with other apps.

## Download and install

A release APK is available in the repository:

**[Download QRApp APK](app/release/app-release.apk)**

1. Download `app-release.apk` to your Android device.
2. Open the downloaded APK.
3. Follow Android's installation prompts. Depending on your device settings, you may need to allow your browser or file manager to install apps from that source.
4. Open **QRApp** after installation.

Only install APK files from sources you trust.

## How to use

### View code history

1. Open **History** from the bottom navigation.
2. Select **Scanned** to review scanned codes, or **Created** to review generated codes.
3. Review an entry's content, code information, and date/time.
4. Use the delete control beside an entry to remove that item from the history list.

### Scan a QR code

1. Open QRApp and select **Scan QR**.
2. Grant camera permission when Android asks for it.
3. Point the camera at a QR code.
4. Use the flashlight control when lighting is poor, or select an image from your device to scan a saved QR code.

### Generate a QR code

1. Open QRApp and select **Create QR**.
2. Open the **QR code type** selector. You can tap to browse the available types or type to search for one.
3. Select the type of information you want to encode, such as a website link, Wi-Fi network, contact, or messaging profile.
4. Fill in the fields shown for the selected type.
5. The QR code preview appears automatically when the required information is entered.
6. Select **Save** to save the QR code, or **Share** to send it to another app.

### Scan a barcode

1. Open QRApp and select **Scan barcode**.
2. Point the camera at the barcode, keeping its bars upright in the camera view.

### Generate a barcode

1. Open QRApp and select **Create barcode**.
2. Choose a barcode format from the **Barcode type** selector.
3. Enter the content according to the selected format's input requirements.
4. The barcode preview appears automatically.
5. Select **Save** to save the barcode, or **Share** to send it to another app.

## Release files

The `app/release/` directory contains the following release artifacts:

| File | Description |
| --- | --- |
| `app-release.apk` | Installable Android application package. |
| `mapping.txt` | Mapping file included with the release. |
| `output-metadata.json` | Release output metadata. |

## Notes

- Camera access is required for live QR code and barcode scanning.
- Be careful when opening links encoded in QR codes, especially when the code comes from an unknown source.
