# TARA AI — Full-Body Interactive 3D GLB Character Specification

TARA AI bundles a complete, original, textured, 24-bone rigged, and morph-targeted glTF 2.0 binary at:
`app/src/main/assets/models/tara_avatar.glb`

## Included Assets & Generator
- `tara_avatar.glb`: glTF 2.0 binary (4 textured primitives, 3,443 vertices, 6,212 triangles, 24 bones, 8 facial morph targets, 5 animation clips)
- `textures/tara_face_skin.png`: Warm Indian skin, facial shading, rose lips, eyebrows, and eye iris/sclera UV texture
- `textures/tara_outfit.png`: Light-blue futuristic crop top with 5-point glowing star emblem & pleated skirt with white hem trim
- `textures/tara_hair.png`: Silky dark hair strands with cyan butterfly hair clip texture
- `textures/tara_shoes.png`: White and light-blue futuristic sneakers with cyan sole trim
- `app/scripts/generate_tara_glb.py`: Reproducible pure-Python GLB 2.0 + PNG builder script

## Skeleton (`skins[0]`, 24 Bones)
- `Hips` -> `Spine` -> `Chest` -> `Neck` -> `Head` -> (`Jaw`, `Eye_L`, `Eye_R`)
- `Chest` -> `Shoulder_L` -> `UpperArm_L` -> `Forearm_L` -> `Hand_L`
- `Chest` -> `Shoulder_R` -> `UpperArm_R` -> `Forearm_R` -> `Hand_R`
- `Hips` -> `Thigh_L` -> `Shin_L` -> `Foot_L`
- `Hips` -> `Thigh_R` -> `Shin_R` -> `Foot_R`
- Secondary bones: `Hair_Back`, `Skirt`

## Facial Morph Targets (8 Blendshapes)
`mouthSmile`, `mouthFrown`, `jawOpen`, `eyeBlinkLeft`, `eyeBlinkRight`, `browInnerUp`, `browDown`, `eyeWide`

## Embedded Animation Clips
`Idle`, `Walk`, `Talk`, `Happy`, `Thinking`
