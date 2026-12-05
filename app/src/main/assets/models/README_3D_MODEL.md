# TARA AI — Full-Body Interactive 3D GLB Character Specification

TARA AI bundles a complete, original, textured, 24-bone rigged, and morph-targeted glTF 2.0 binary at:
`app/src/main/assets/models/tara_avatar.glb`

## Included Assets & Generator
- `tara_avatar.glb`: glTF 2.0 binary (4 textured primitives, 4,542 vertices, 8,328 triangles, 24 bones, 8 facial morph targets, 5 animation clips)
- `textures/tara_face_skin.png`: Photorealistic Indian face skin, facial contours, rosy lips, eyebrows, and detailed eye iris/sclera UV texture (512x512)
- `textures/tara_outfit.png`: Photorealistic light-blue crop top with glowing 5-point star emblem & pleated skirt with star buckle, charms, and double cyan hem trim (512x512)
- `textures/tara_hair.png`: Silky dark wavy hair strands with volume sheen and glowing cyan butterfly hair clip texture (512x512)
- `textures/tara_shoes.png`: White and light-blue futuristic sneakers with cyan glowing sole and laces (512x512)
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
