# Blobbo (Android virtual pet overlay)

Stage 1 of 6 is implemented. See the chat for the full roadmap.

## Layout
- `blob/`    BlobBody (physics + squish springs), BlobBrain (idle personality + reactions),
             BlobFace (expressions, blink, gaze), BlobRenderer (all drawing, no image assets), BlobView (touch)
- `overlay/` OverlayService (window, frame loop, screen on/off pause, position saving)
- `data/`    Prefs (saved position)

## Build without Android Studio
Upload the contents of this folder to a GitHub repo. The Actions tab builds the APK
(artifact `Blobbo-APK`). Or open the folder in Android Studio and press Run.

## Use
Open the app, tap "Wake up Blobbo", allow "Display over other apps", tap again.
Stop him from the notification ("Send to bed").
Tap = reaction. Double tap = spin. Hold = struggle (gets dizzy). Drag + release = fall and bounce.
