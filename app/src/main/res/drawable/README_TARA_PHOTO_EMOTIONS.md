# TARA Photo Emotion Assets

The active assistant screen now uses a single photo-first portrait component instead of the 3D stage.

To supply the 20 expression variants, add these drawable files under `app/src/main/res/drawable/`:

- `tara_emotion_neutral.png`
- `tara_emotion_gentle_smile.png`
- `tara_emotion_happy.png`
- `tara_emotion_excited.png`
- `tara_emotion_laughing.png`
- `tara_emotion_listening.png`
- `tara_emotion_thinking.png`
- `tara_emotion_confused.png`
- `tara_emotion_curious.png`
- `tara_emotion_surprised.png`
- `tara_emotion_shocked.png`
- `tara_emotion_concerned.png`
- `tara_emotion_sad.png`
- `tara_emotion_disappointed.png`
- `tara_emotion_comforting.png`
- `tara_emotion_calm.png`
- `tara_emotion_serious.png`
- `tara_emotion_explaining.png`
- `tara_emotion_encouraging.png`
- `tara_emotion_waving.png`

All images must be derived from the same approved TARA master portrait and preserve the same face, hair, outfit, framing and lighting. Do not substitute unrelated faces. Until a matching drawable exists, the component safely displays `img_tara_female`.

The assistant selects the expression from the current conversation emotion/state and crossfades between available portrait assets. The Avatar Studio provides a local expression preview selector.
