# TARA Photo Emotion Avatar

The assistant screen now uses a photo avatar instead of rendering the 3D character surface.
The AI emotion directive is mapped to one of 20 named expression assets by
`TaraPhotoEmotion`.

## Add the generated images

Extract the supplied `TARA_20_Emotion_Photos.zip` and copy its 20 JPEG files into:

`app/src/main/assets/emotions/`

Expected filenames are:

`01_neutral.jpg`, `02_gentle_smile.jpg`, `03_happy.jpg`, `04_laughing.jpg`,
`05_warm_affection.jpg`, `06_shy.jpg`, `07_sad.jpg`, `08_worried.jpg`,
`09_surprised.jpg`, `10_curious.jpg`, `11_thinking.jpg`, `12_confused.jpg`,
`13_serious.jpg`, `14_annoyed.jpg`, `15_excited.jpg`, `16_calm.jpg`,
`17_confident.jpg`, `18_playful_wink.jpg`, `19_sleepy.jpg`, `20_grateful.jpg`.

If an asset is not present, the UI falls back to the existing TARA portrait drawable.
The 3D source files are intentionally left in the repository for now; they are no longer
used by the assistant screen. They should only be deleted after confirming no other
screen, settings flow, or tests still references them.
