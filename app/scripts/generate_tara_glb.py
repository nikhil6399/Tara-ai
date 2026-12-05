#!/usr/bin/env python3
"""
Procedural 3D Digital Human Asset Generator for TARA AI.
Generates an original adult Indian female 3D character (`tara_avatar.glb`) in glTF 2.0 binary format
using Python standard library only (zero external dependencies).

Includes:
- Embedded PNG PBR base-color textures (face/skin, light-blue futuristic star outfit, silky dark hair, sneakers)
- Anatomically proportioned full-body meshes from head to feet (head, ears, nose, lips, eyelids, 2 eyeballs,
  layered flowing hair + cyan butterfly clip, neck, torso, crop top with star emblem, translucent sleeves,
  pleated skirt + star belt, legs, sneakers/feet, and 5-finger articulated hands)
- 24-bone humanoid skeleton (`skins[0]` with `JOINTS_0`, `WEIGHTS_0`, `inverseBindMatrices`)
- 8 ARKit/VRM-compatible facial morph targets (`mouthSmile`, `mouthFrown`, `jawOpen`, `eyeBlinkLeft`,
  `eyeBlinkRight`, `browInnerUp`, `browDown`, `eyeWide`)
- 5 animation clips (`Idle`, `Walk`, `Talk`, `Happy`, `Thinking`)
"""

import json
import math
import os
import struct
import zlib

# ==============================================================================
# 1. Pure Python PNG Generator (RGBA -> PNG bytes)
# ==============================================================================

def make_png(width, height, pixel_fn):
    raw = bytearray()
    for y in range(height):
        raw.append(0)  # filter type 0 (None)
        v = y / max(1, height - 1)
        for x in range(width):
            u = x / max(1, width - 1)
            r, g, b, a = pixel_fn(u, v, x, y)
            raw.extend((
                max(0, min(255, int(r))),
                max(0, min(255, int(g))),
                max(0, min(255, int(b))),
                max(0, min(255, int(a))),
            ))

    def chunk(tag, data):
        crc = zlib.crc32(tag + data) & 0xFFFFFFFF
        return struct.pack(">I", len(data)) + tag + data + struct.pack(">I", crc)

    ihdr = struct.pack(">IIBBBBB", width, height, 8, 6, 0, 0, 0)
    idat = zlib.compress(bytes(raw), level=6)
    return (
        b"\x89PNG\r\n\x1a\n"
        + chunk(b"IHDR", ihdr)
        + chunk(b"IDAT", idat)
        + chunk(b"IEND", b"")
    )


def build_face_skin_png(w=512, h=512):
    # UV layout:
    # u in [0, 1], v in [0, 1] (top=0, bottom=1)
    # Front of face centers around u = 0.50, v = 0.30..0.72
    # Lower strip v in [0.80..1.00] is reserved for eyeballs (left u=0.0..0.5, right u=0.5..1.0)
    def px(u, v, x, y):
        # Eyeball texture region in bottom strip (v >= 0.80)
        if v >= 0.80:
            eu = (u * 2.0) % 1.0
            ev = (v - 0.80) / 0.20
            dx = (eu - 0.5) * 2.0
            dy = (ev - 0.5) * 2.0
            dist = math.hypot(dx, dy)
            if dist < 0.14:
                # Pupil
                return (14, 14, 20, 255)
            elif dist < 0.34:
                # Warm Indian dark-hazel iris with subtle radial shimmer
                ang = math.atan2(dy, dx)
                shimmer = 0.5 + 0.5 * math.sin(ang * 14.0)
                r = 68 + shimmer * 22
                g = 42 + shimmer * 16
                b = 30 + shimmer * 12
                # Specular glint top-right
                if math.hypot(dx - 0.14, dy + 0.14) < 0.08:
                    return (248, 252, 255, 255)
                return (r, g, b, 255)
            elif dist < 0.39:
                # Limbal ring
                return (32, 22, 20, 255)
            else:
                # Clean warm sclera
                return (246, 243, 245, 255)

        # Warm glowing Indian medium-fair skin base with subtle subsurface blush
        base_r, base_g, base_b = 234.0, 189.0, 162.0
        # Gentle vertical & cheek warmth
        cheek_l = math.exp(-((u - 0.37) ** 2 / 0.0045 + (v - 0.49) ** 2 / 0.0035))
        cheek_r = math.exp(-((u - 0.63) ** 2 / 0.0045 + (v - 0.49) ** 2 / 0.0035))
        blush = min(1.0, cheek_l + cheek_r)
        r = base_r + blush * 16.0
        g = base_g - blush * 14.0
        b = base_b - blush * 12.0

        # Subtle nose bridge highlight
        nose_hi = math.exp(-((u - 0.50) ** 2 / 0.0005 + (v - 0.47) ** 2 / 0.008))
        r += nose_hi * 12.0
        g += nose_hi * 10.0
        b += nose_hi * 8.0

        # Soft natural dark eyebrows (aligned with head_pos brow UV: u=0.5+-0.082, v=0.285)
        for sign in (-1.0, 1.0):
            bu = 0.50 + sign * 0.082
            du = (u - bu) / 0.052
            arch_v = 0.285 - 0.014 * math.cos(du * 1.4) + 0.005 * sign * du
            dv = (v - arch_v) / 0.008
            brow_w = math.exp(-(du * du * 1.5 + dv * dv * 2.4))
            if abs(du) < 1.1:
                r = r * (1.0 - 0.80 * brow_w) + 32.0 * 0.80 * brow_w
                g = g * (1.0 - 0.80 * brow_w) + 23.0 * 0.80 * brow_w
                b = b * (1.0 - 0.80 * brow_w) + 26.0 * 0.80 * brow_w

        # Subtle upper lash / eyeliner arc around eye sockets (u=0.5+-0.075, v=0.352)
        for sign in (-1.0, 1.0):
            eu = 0.50 + sign * 0.075
            du = (u - eu) / 0.040
            dv = (v - 0.352) / 0.011
            lash = math.exp(-(du * du * 1.8 + dv * dv * 2.8))
            if lash > 0.25:
                k = 0.55 * lash
                r = r * (1.0 - k) + 34.0 * k
                g = g * (1.0 - k) + 26.0 * k
                b = b * (1.0 - k) + 34.0 * k

        # Soft rosy-crimson lips aligned with sculpted lip (tv=0.32 -> tex_v=0.530)
        lu = (u - 0.50) / 0.055
        lv = (v - 0.530) / 0.019
        if abs(lu) < 1.25 and abs(lv) < 1.5:
            cupid = 0.22 * math.cos(lu * 3.14159)
            lip_dist = (lu * lu) * 0.85 + ((lv + cupid * 0.2) * (lv + cupid * 0.2)) * 1.35
            lip_w = math.exp(-max(0.0, lip_dist - 0.28) * 5.0) if lip_dist < 1.15 else 0.0
            r = r * (1.0 - 0.82 * lip_w) + 198.0 * 0.82 * lip_w
            g = g * (1.0 - 0.82 * lip_w) + 74.0 * 0.82 * lip_w
            b = b * (1.0 - 0.82 * lip_w) + 98.0 * 0.82 * lip_w

        # Subtle neck / jawline shadow at top/bottom
        shade = 1.0 - 0.08 * max(0.0, (v - 0.72) / 0.08)
        return (r * shade, g * shade, b * shade, 255)

    return make_png(w, h, px)


def build_outfit_png(w=512, h=512):
    # Light-blue futuristic fabric with glowing star emblem center, crisp white hem trim, cyan star buckle
    def px(u, v, x, y):
        # Gradient light sky blue -> futuristic cerulean
        r = 102.0 + 42.0 * math.sin(v * 3.14)
        g = 178.0 + 36.0 * math.sin(v * 3.14)
        b = 248.0

        # Subtle pleated vertical folds for skirt region (u repeats)
        pleat = 0.08 * math.sin(u * math.pi * 24.0)
        r *= (1.0 + pleat)
        g *= (1.0 + pleat)
        b = min(255.0, b * (1.0 + pleat * 0.6))

        # Crisp glowing white futuristic trim band near bottom (v in 0.86..0.93)
        if 0.86 <= v <= 0.93:
            return (242, 249, 255, 255)
        if 0.04 <= v <= 0.08:
            return (230, 245, 255, 255)

        # Glowing sharp 5-point futuristic star emblem around center (u=0.5, v=0.45)
        dx = u - 0.50
        dy = v - 0.45
        rad = math.hypot(dx, dy)
        ang = (math.atan2(dy, dx) + math.pi / 2.0) % (2.0 * math.pi)
        sector = (2.0 * math.pi) / 5.0
        a_local = abs((ang % sector) - sector * 0.5)
        # Sharp triangular star arm boundary
        t_arm = a_local / (sector * 0.5)
        star_r = 0.044 / max(0.32, (1.0 - t_arm) * 0.42 + t_arm * 1.0)
        if rad < star_r:
            core = 1.0 - (rad / max(0.001, star_r)) * 0.22
            return (220 * core + 35, 250 * core + 5, 255, 255)
        elif rad < star_r + 0.022:
            glow = 1.0 - (rad - star_r) / 0.022
            r = r * (1.0 - glow * 0.65) + 110 * glow * 0.65
            g = g * (1.0 - glow * 0.65) + 240 * glow * 0.65
            b = 255

        return (r, g, b, 255)

    return make_png(w, h, px)


def build_hair_png(w=256, h=256):
    # Silky dark espresso-black hair with vertical strand highlights; top corner cyan butterfly clip accent
    def px(u, v, x, y):
        if u > 0.80 and v < 0.20:
            # Glowing cyan butterfly clip
            return (90, 225, 255, 255)
        strand = 0.5 + 0.5 * math.sin(u * 140.0 + math.sin(v * 12.0) * 1.4)
        sheen = math.exp(-((v - 0.35) ** 2) / 0.03) * 0.45
        r = 24.0 + strand * 16.0 + sheen * 36.0
        g = 19.0 + strand * 12.0 + sheen * 28.0
        b = 26.0 + strand * 15.0 + sheen * 38.0
        return (r, g, b, 255)

    return make_png(w, h, px)


def build_shoes_png(w=256, h=256):
    # Clean white & light-blue futuristic sneakers with glowing cyan sole trim
    def px(u, v, x, y):
        if v > 0.78:
            # Glowing cyan futuristic sole rim
            return (70, 220, 255, 255)
        if v > 0.65:
            # Crisp white midsole
            return (245, 249, 255, 255)
        # Light-blue mesh upper + white laces stripe
        if 0.42 <= u <= 0.58 and 0.15 <= v <= 0.62:
            if int(v * 28) % 2 == 0:
                return (246, 250, 255, 255)
        return (130, 198, 252, 255)

    return make_png(w, h, px)


# ==============================================================================
# 2. Math & Matrix Helpers
# ==============================================================================

def normalize(v):
    l = math.sqrt(v[0] * v[0] + v[1] * v[1] + v[2] * v[2])
    if l < 1e-8:
        return (0.0, 1.0, 0.0)
    return (v[0] / l, v[1] / l, v[2] / l)


def mat_identity():
    return [1.0, 0.0, 0.0, 0.0,
            0.0, 1.0, 0.0, 0.0,
            0.0, 0.0, 1.0, 0.0,
            0.0, 0.0, 0.0, 1.0]


def mat_translate(tx, ty, tz):
    # Column-major glTF matrix
    return [1.0, 0.0, 0.0, 0.0,
            0.0, 1.0, 0.0, 0.0,
            0.0, 0.0, 1.0, 0.0,
            float(tx), float(ty), float(tz), 1.0]


# ==============================================================================
# 3. Sculpted Humanoid Mesh Builder with Rigging & Morph Targets
# ==============================================================================

class PrimitiveBuilder:
    def __init__(self, material_idx, has_morphs=False):
        self.material_idx = material_idx
        self.has_morphs = has_morphs
        self.positions = []   # (x,y,z)
        self.normals = []     # (nx,ny,nz)
        self.uvs = []         # (u,v)
        self.joints = []      # (j0,j1,j2,j3)
        self.weights = []     # (w0,w1,w2,w3)
        self.indices = []     # int
        self.morph_names = [
            "mouthSmile",
            "mouthFrown",
            "jawOpen",
            "eyeBlinkLeft",
            "eyeBlinkRight",
            "browInnerUp",
            "browDown",
            "eyeWide",
        ]
        self.morph_deltas = [[] for _ in self.morph_names] if has_morphs else []

    def add_vertex(self, pos, norm, uv, j4, w4, morph_fn=None):
        idx = len(self.positions)
        self.positions.append((float(pos[0]), float(pos[1]), float(pos[2])))
        self.normals.append(normalize(norm))
        self.uvs.append((float(uv[0]), float(uv[1])))
        self.joints.append((int(j4[0]), int(j4[1]), int(j4[2]), int(j4[3])))
        sw = sum(w4)
        if sw <= 1e-6:
            w4 = (1.0, 0.0, 0.0, 0.0)
        else:
            w4 = tuple(float(w / sw) for w in w4)
        self.weights.append(w4)
        if self.has_morphs:
            deltas = morph_fn(pos) if morph_fn else [(0.0, 0.0, 0.0)] * len(self.morph_names)
            for m_i, d in enumerate(deltas):
                self.morph_deltas[m_i].append((float(d[0]), float(d[1]), float(d[2])))
        return idx

    def add_grid(self, rows, cols, v_fn, j_fn, uv_scale=(1.0, 1.0), uv_offset=(0.0, 0.0), morph_fn=None):
        grid = []
        for r in range(rows + 1):
            tv = r / rows
            row_idx = []
            for c in range(cols + 1):
                tu = c / cols
                pos, norm = v_fn(tu, tv)
                j4, w4 = j_fn(pos, tu, tv)
                u = uv_offset[0] + tu * uv_scale[0]
                v = uv_offset[1] + tv * uv_scale[1]
                row_idx.append(self.add_vertex(pos, norm, (u, v), j4, w4, morph_fn))
            grid.append(row_idx)
        for r in range(rows):
            for c in range(cols):
                a = grid[r][c]
                b = grid[r][c + 1]
                d = grid[r + 1][c]
                e = grid[r + 1][c + 1]
                self.indices.extend([a, d, b, b, d, e])

    def add_lofted_tube(self, profiles, cols, j_fn, uv_box=(0.0, 0.0, 1.0, 1.0), close_caps=False, morph_fn=None, radius_mod_fn=None):
        """
        profiles: list of (y_val, rx, rz, cx, cz) from bottom to top.
        radius_mod_fn: optional (tu, tv) -> float scale multiplier on rx, rz for sculpted pleats/folds.
        """
        rows = len(profiles) - 1
        grid = []
        u0, v0, u1, v1 = uv_box
        for r, (py, rx, rz, cx, cz) in enumerate(profiles):
            tv = r / max(1, rows)
            row_idx = []
            # Compute tangent slope for smooth anatomical normals
            y_prev, rx_prev, rz_prev, _, _ = profiles[max(0, r - 1)]
            y_next, rx_next, rz_next, _, _ = profiles[min(rows, r + 1)]
            dy = max(1e-4, y_next - y_prev)
            dr_avg = ((rx_next - rx_prev) + (rz_next - rz_prev)) * 0.5 / dy

            for c in range(cols + 1):
                tu = c / cols
                ang = (tu - 0.5) * 2.0 * math.pi
                sa, ca = math.sin(ang), math.cos(ang)
                rmod = radius_mod_fn(tu, tv) if radius_mod_fn else 1.0
                cur_rx = rx * rmod
                cur_rz = rz * rmod
                px = cx + sa * cur_rx
                pz = cz + ca * cur_rz
                nx = sa / max(0.01, cur_rx)
                nz = ca / max(0.01, cur_rz)
                ny = -dr_avg * math.hypot(nx, nz)
                pos = (px, py, pz)
                norm = normalize((nx, ny, nz))
                j4, w4 = j_fn(pos, tu, tv)
                u = u0 + tu * (u1 - u0)
                v = v0 + (1.0 - tv) * (v1 - v0)
                row_idx.append(self.add_vertex(pos, norm, (u, v), j4, w4, morph_fn))
            grid.append(row_idx)

        for r in range(rows):
            for c in range(cols):
                a = grid[r][c]
                b = grid[r][c + 1]
                d = grid[r + 1][c]
                e = grid[r + 1][c + 1]
                self.indices.extend([a, b, d, b, e, d])

        if close_caps and len(profiles) >= 2:
            for cap_r, is_top in ((0, False), (rows, True)):
                py, _, _, cx, cz = profiles[cap_r]
                c_pos = (cx, py, cz)
                c_norm = (0.0, 1.0 if is_top else -1.0, 0.0)
                j4, w4 = j_fn(c_pos, 0.5, 1.0 if is_top else 0.0)
                center = self.add_vertex(c_pos, c_norm, (0.5, 0.5), j4, w4, morph_fn)
                ring = grid[cap_r]
                for c in range(cols):
                    if is_top:
                        self.indices.extend([center, ring[c], ring[c + 1]])
                    else:
                        self.indices.extend([center, ring[c + 1], ring[c]])


# ==============================================================================
# 4. Skeleton Definition (24 Bones, Humanoid Proportions ~1.66m height)
# ==============================================================================
# Joint index map:
# 0: Hips          (0.000, 0.880, 0.000)
# 1: Spine         (0.000, 0.990, 0.000)  rel (0, 0.11, 0)
# 2: Chest         (0.000, 1.160, 0.000)  rel (0, 0.17, 0)
# 3: Neck          (0.000, 1.370, 0.000)  rel (0, 0.21, 0)
# 4: Head          (0.000, 1.455, 0.000)  rel (0, 0.085, 0)
# 5: Jaw           (0.000, 1.475, 0.025)  rel (0, 0.02, 0.025)
# 6: Eye_L         (0.033, 1.545, 0.082)  rel (0.033, 0.090, 0.082)
# 7: Eye_R         (-0.033, 1.545, 0.082) rel (-0.033, 0.090, 0.082)
# 8: Shoulder_L    (0.075, 1.310, 0.000)  rel (0.075, 0.150, 0)
# 9: UpperArm_L    (0.150, 1.300, 0.000)  rel (0.075, -0.010, 0)
# 10: Forearm_L    (0.205, 1.065, 0.010)  rel (0.055, -0.235, 0.01)
# 11: Hand_L       (0.245, 0.855, 0.030)  rel (0.040, -0.210, 0.02)
# 12: Shoulder_R   (-0.075, 1.310, 0.000) rel (-0.075, 0.150, 0)
# 13: UpperArm_R   (-0.150, 1.300, 0.000) rel (-0.075, -0.010, 0)
# 14: Forearm_R    (-0.205, 1.065, 0.010) rel (-0.055, -0.235, 0.01)
# 15: Hand_R       (-0.245, 0.855, 0.030) rel (-0.040, -0.210, 0.02)
# 16: Thigh_L      (0.088, 0.835, 0.000)  rel (0.088, -0.045, 0)
# 17: Shin_L       (0.085, 0.455, 0.005)  rel (-0.003, -0.380, 0.005)
# 18: Foot_L       (0.085, 0.080, 0.010)  rel (0.000, -0.375, 0.005)
# 19: Thigh_R      (-0.088, 0.835, 0.000) rel (-0.088, -0.045, 0)
# 20: Shin_R       (-0.085, 0.455, 0.005) rel (0.003, -0.380, 0.005)
# 21: Foot_R       (-0.085, 0.080, 0.010) rel (0.000, -0.375, 0.005)
# 22: Hair_Back    (0.000, 1.490, -0.055) rel (0.000, 0.035, -0.055)
# 23: Skirt        (0.000, 0.855, 0.000)  rel (0.000, -0.025, 0.0)

BONES = [
    ("Hips",       -1, (0.000,  0.880,  0.000)),
    ("Spine",       0, (0.000,  0.110,  0.000)),
    ("Chest",       1, (0.000,  0.170,  0.000)),
    ("Neck",        2, (0.000,  0.210,  0.000)),
    ("Head",        3, (0.000,  0.085,  0.000)),
    ("Jaw",         4, (0.000,  0.020,  0.025)),
    ("Eye_L",       4, (0.033,  0.090,  0.082)),
    ("Eye_R",       4, (-0.033, 0.090,  0.082)),
    ("Shoulder_L",  2, (0.075,  0.150,  0.000)),
    ("UpperArm_L",  8, (0.075, -0.010,  0.000)),
    ("Forearm_L",   9, (0.055, -0.235,  0.010)),
    ("Hand_L",     10, (0.040, -0.210,  0.020)),
    ("Shoulder_R",  2, (-0.075, 0.150,  0.000)),
    ("UpperArm_R", 12, (-0.075,-0.010,  0.000)),
    ("Forearm_R",  13, (-0.055,-0.235,  0.010)),
    ("Hand_R",     14, (-0.040,-0.210,  0.020)),
    ("Thigh_L",     0, (0.088, -0.045,  0.000)),
    ("Shin_L",     16, (-0.003,-0.380,  0.005)),
    ("Foot_L",     17, (0.000, -0.375,  0.005)),
    ("Thigh_R",     0, (-0.088,-0.045,  0.000)),
    ("Shin_R",     19, (0.003, -0.380,  0.005)),
    ("Foot_R",     20, (0.000, -0.375,  0.005)),
    ("Hair_Back",   4, (0.000,  0.035, -0.055)),
    ("Skirt",       0, (0.000, -0.025,  0.000)),
]


def compute_bone_world_positions():
    world = [None] * len(BONES)
    for i, (_, parent, rel) in enumerate(BONES):
        if parent == -1:
            world[i] = rel
        else:
            pw = world[parent]
            world[i] = (pw[0] + rel[0], pw[1] + rel[1], pw[2] + rel[2])
    return world


def build_character_primitives():
    # Materials:
    # 0 = Face & Skin (tara_face_skin.png)
    # 1 = Light-Blue Futuristic Outfit (tara_outfit.png)
    # 2 = Silky Dark Hair + Cyan Butterfly Clip (tara_hair.png)
    # 3 = White/Blue Futuristic Sneakers (tara_shoes.png)
    skin_prim = PrimitiveBuilder(material_idx=0, has_morphs=True)
    outfit_prim = PrimitiveBuilder(material_idx=1, has_morphs=False)
    hair_prim = PrimitiveBuilder(material_idx=2, has_morphs=False)
    shoes_prim = PrimitiveBuilder(material_idx=3, has_morphs=False)

    # ------------------------------------------------------------------
    # A. SCULPTED HEAD, FACE, NECK, EARS, EYELIDS & 8 FACIAL MORPH TARGETS
    # ------------------------------------------------------------------
    def head_morph(pos):
        x, y, z = pos
        ax = abs(x)
        # Local coords relative to Head center (0, 1.545, 0)
        dy = y - 1.545
        smile = (0.0, 0.0, 0.0)
        frown = (0.0, 0.0, 0.0)
        jaw = (0.0, 0.0, 0.0)
        blink_l = (0.0, 0.0, 0.0)
        blink_r = (0.0, 0.0, 0.0)
        brow_up = (0.0, 0.0, 0.0)
        brow_dn = (0.0, 0.0, 0.0)
        eye_wide = (0.0, 0.0, 0.0)

        # Mouth region (y around 1.495, z > 0.04)
        if z > 0.035 and 1.455 <= y <= 1.525 and ax < 0.055:
            mouth_w = math.exp(-((ax - 0.022) ** 2 / 0.0005 + (y - 1.494) ** 2 / 0.0003))
            corner_w = math.exp(-((ax - 0.026) ** 2 / 0.0003 + (y - 1.494) ** 2 / 0.0002))
            smile = (0.0045 * (1 if x >= 0 else -1) * corner_w, 0.0065 * corner_w, -0.002 * corner_w)
            frown = (-0.002 * (1 if x >= 0 else -1) * corner_w, -0.0065 * corner_w, 0.0)
            if y <= 1.497:
                jaw_w = math.exp(-((ax) ** 2 / 0.0009 + (y - 1.475) ** 2 / 0.0009))
                jaw = (0.0, -0.018 * jaw_w, -0.004 * jaw_w)

        # Chin follows jaw open smoothly
        if 1.425 <= y < 1.475 and z > 0.01:
            chin_w = (1.475 - y) / 0.05
            jaw = (0.0, -0.016 * min(1.0, chin_w + 0.3), -0.005 * min(1.0, chin_w + 0.3))

        # Upper eyelids (y around 1.552..1.568, z > 0.05)
        if z > 0.055 and 1.545 <= y <= 1.572 and 0.014 <= ax <= 0.055:
            lid_w = math.exp(-((ax - 0.033) ** 2 / 0.00025 + (y - 1.558) ** 2 / 0.00012))
            if x > 0:
                blink_l = (0.0, -0.013 * lid_w, 0.004 * lid_w)
            else:
                blink_r = (0.0, -0.013 * lid_w, 0.004 * lid_w)
            eye_wide = (0.0, 0.007 * lid_w, 0.001 * lid_w)

        # Eyebrows (y around 1.572..1.595, z > 0.055)
        if z > 0.050 and 1.568 <= y <= 1.602 and 0.010 <= ax <= 0.060:
            bw = math.exp(-((ax - 0.032) ** 2 / 0.0005 + (y - 1.584) ** 2 / 0.00018))
            inner_bias = max(0.0, 1.0 - ax / 0.055)
            brow_up = (0.0, 0.009 * bw * (0.4 + inner_bias), 0.0)
            brow_dn = (0.0, -0.008 * bw * (0.5 + inner_bias), 0.002 * bw)

        return [smile, frown, jaw, blink_l, blink_r, brow_up, brow_dn, eye_wide]

    def head_pos(tu, tv):
        # Smooth anatomical Indian female head sphere-loft with soft jawline, cheekbones, nose, lip contour
        # tu: 0..1 around Y (0.5 = front +Z facing!), tv: 0 (chin/neck base) .. 1 (top crown)
        phi = (tu - 0.5) * 2.0 * math.pi  # 0 at front +Z
        theta = tv * math.pi              # 0 bottom .. pi top
        sin_t = math.sin(theta)
        cos_t = math.cos(theta)

        # Base cranium / slender oval face
        rx = 0.086 * sin_t
        rz = 0.098 * sin_t
        y = 1.548 - 0.115 * cos_t

        # Taper jaw delicately on lower face (tv < 0.45)
        if tv < 0.45:
            taper = 0.68 + 0.32 * (tv / 0.45)
            rx *= taper
            rz *= (0.72 + 0.28 * (tv / 0.45))

        x = math.sin(phi) * rx
        z = math.cos(phi) * rz

        # Sculpt front face features where cos(phi) > 0.2
        front = max(0.0, math.cos(phi))
        if front > 0.05:
            ang_front = abs(phi)
            # Gentle feminine cheekbones
            cheek = math.exp(-((ang_front - 0.55) ** 2 / 0.12 + (tv - 0.44) ** 2 / 0.015))
            z += cheek * 0.010
            # Delicate nose bridge & tip
            nose = math.exp(-((ang_front) ** 2 / 0.025 + (tv - 0.46) ** 2 / 0.006))
            nose_bridge = math.exp(-((ang_front) ** 2 / 0.018 + (tv - 0.52) ** 2 / 0.012))
            z += nose * 0.018 + nose_bridge * 0.010
            # Soft lip fullness
            lip = math.exp(-((ang_front) ** 2 / 0.06 + (tv - 0.32) ** 2 / 0.003))
            z += lip * 0.009
            # Subtle eye socket recess so eyeballs sit cleanly inside
            for sgn in (-1.0, 1.0):
                eye_d = ((ang_front - 0.36) ** 2 / 0.022 + (tv - 0.54) ** 2 / 0.004)
                if eye_d < 1.8:
                    z -= math.exp(-eye_d * 2.2) * 0.008

        # Approximate normal radially outward from head center (0, 1.545, 0)
        norm = normalize((x, (y - 1.545) * 0.9, z))
        return (x, y, z), norm

    # Map head UVs so front face (tu 0.25..0.75) aligns with face skin texture (u 0..1, v 0.05..0.76)
    def head_uv_fn(pos, tu, tv):
        return ((4,), (1.0,))

    # Build sculpted head directly with front-centered UV (ultra-smooth anatomical grid)
    head_rows, head_cols = 36, 44
    head_grid = []
    for r in range(head_rows + 1):
        tv = r / head_rows
        row_idx = []
        for c in range(head_cols + 1):
            tu = c / head_cols
            pos, norm = head_pos(tu, tv)
            # Front tu=0.5 -> tex_u=0.5; wrap back symmetrically cleanly
            tex_u = max(0.01, min(0.99, 0.5 + (tu - 0.5) * 1.35))
            tex_v = max(0.02, min(0.76, 0.76 - tv * 0.72))
            row_idx.append(skin_prim.add_vertex(pos, norm, (tex_u, tex_v), (4, 0, 0, 0), (1.0, 0.0, 0.0, 0.0), head_morph))
        head_grid.append(row_idx)
    for r in range(head_rows):
        for c in range(head_cols):
            a = head_grid[r][c]
            b = head_grid[r][c + 1]
            d = head_grid[r + 1][c]
            e = head_grid[r + 1][c + 1]
            skin_prim.indices.extend([a, b, d, b, e, d])

    # Eyeballs (Eye_L bone 6, Eye_R bone 7) UV mapped into bottom strip v=0.80..1.00
    for bone_idx, ex, u0_off in ((6, 0.032, 0.0), (7, -0.032, 0.5)):
        def eye_fn(tu, tv, ecx=ex):
            phi = (tu - 0.5) * math.pi * 1.4
            theta = (tv - 0.5) * math.pi * 1.4
            r = 0.0155
            nx = math.cos(theta) * math.sin(phi)
            ny = math.sin(theta)
            nz = math.cos(theta) * math.cos(phi)
            return (ecx + nx * r, 1.546 + ny * r, 0.080 + nz * r), (nx, ny, nz)

        def eye_j(pos, tu, tv, b=bone_idx):
            return (b, 4, 0, 0), (1.0, 0.0, 0.0, 0.0)

        skin_prim.add_grid(14, 18, eye_fn, eye_j, uv_scale=(0.46, 0.18), uv_offset=(u0_off + 0.02, 0.81))

    # Neck (blended between Chest=2, Neck=3, Head=4)
    neck_profiles = [
        (1.345, 0.056, 0.052, 0.0, 0.0),
        (1.380, 0.044, 0.044, 0.0, 0.002),
        (1.425, 0.042, 0.043, 0.0, 0.004),
        (1.465, 0.048, 0.050, 0.0, 0.006),
    ]
    skin_prim.add_lofted_tube(
        neck_profiles, 22,
        lambda pos, tu, tv: ((3, 4 if tv > 0.5 else 2, 0, 0), (0.65, 0.35, 0.0, 0.0)),
        uv_box=(0.1, 0.65, 0.3, 0.76)
    )

    # Ears (Left & Right, bone 4)
    for side in (-1.0, 1.0):
        ear_profiles = [
            (1.515, 0.008, 0.014, side * 0.088, -0.006),
            (1.540, 0.011, 0.018, side * 0.092, -0.008),
            (1.568, 0.009, 0.015, side * 0.089, -0.006),
        ]
        skin_prim.add_lofted_tube(
            ear_profiles, 12,
            lambda pos, tu, tv: ((4, 0, 0, 0), (1.0, 0.0, 0.0, 0.0)),
            uv_box=(0.05, 0.4, 0.15, 0.55), close_caps=True
        )

    # ------------------------------------------------------------------
    # B. LONG LAYERED DARK HAIR + CYAN BUTTERFLY CLIP
    # ------------------------------------------------------------------
    # Hair Crown Cap (Bone 4 Head)
    crown_profiles = [
        (1.545, 0.096, 0.106, 0.0, -0.006),
        (1.595, 0.098, 0.108, 0.0, -0.006),
        (1.635, 0.084, 0.094, 0.0, -0.006),
        (1.662, 0.046, 0.052, 0.0, -0.004),
        (1.672, 0.006, 0.006, 0.0, -0.004),
    ]
    hair_prim.add_lofted_tube(
        crown_profiles, 32,
        lambda pos, tu, tv: ((4, 0, 0, 0), (1.0, 0.0, 0.0, 0.0)),
        uv_box=(0.0, 0.05, 0.72, 0.95), close_caps=True
    )

    # Flowing Back Hair Cascade (Bone 22 Hair_Back + Chest 2 / Head 4)
    back_hair_profiles = [
        (1.130, 0.135, 0.055, 0.0, -0.098),
        (1.240, 0.130, 0.058, 0.0, -0.092),
        (1.360, 0.118, 0.058, 0.0, -0.082),
        (1.480, 0.105, 0.056, 0.0, -0.068),
        (1.585, 0.095, 0.050, 0.0, -0.050),
    ]
    hair_prim.add_lofted_tube(
        back_hair_profiles, 24,
        lambda pos, tu, tv: ((22, 4 if tv > 0.6 else 2, 0, 0), (0.72, 0.28, 0.0, 0.0)),
        uv_box=(0.0, 0.10, 0.72, 0.98), close_caps=True
    )

    # Soft Side-Framing Locks (Left & Right) + Bangs
    for side in (-1.0, 1.0):
        lock_profiles = [
            (1.250, 0.022, 0.025, side * 0.112, 0.032),
            (1.370, 0.025, 0.028, side * 0.104, 0.036),
            (1.485, 0.026, 0.030, side * 0.096, 0.030),
            (1.585, 0.028, 0.034, side * 0.082, 0.026),
        ]
        hair_prim.add_lofted_tube(
            lock_profiles, 16,
            lambda pos, tu, tv: ((4, 22, 0, 0), (0.75, 0.25, 0.0, 0.0)),
            uv_box=(0.05, 0.15, 0.68, 0.95), close_caps=True
        )

    # Glowing Cyan Butterfly Hair Clip (Right temple of head, UV corner u>0.75, v<0.25)
    clip_profiles = [
        (1.612, 0.022, 0.008, 0.078, 0.072),
        (1.628, 0.028, 0.010, 0.080, 0.074),
        (1.644, 0.018, 0.008, 0.078, 0.072),
    ]
    hair_prim.add_lofted_tube(
        clip_profiles, 12,
        lambda pos, tu, tv: ((4, 0, 0, 0), (1.0, 0.0, 0.0, 0.0)),
        uv_box=(0.78, 0.02, 0.98, 0.22), close_caps=True
    )

    # ------------------------------------------------------------------
    # C. TORSO, CROP TOP WITH STAR EMBLEM, MIDRIFF, PLEATED SKIRT
    # ------------------------------------------------------------------
    # Visible Midriff / Waist (Spine bone 1 + Hips bone 0)
    waist_profiles = [
        (0.900, 0.114, 0.086, 0.0, 0.0),
        (0.960, 0.098, 0.076, 0.0, 0.0),
        (1.025, 0.094, 0.074, 0.0, 0.002),
        (1.095, 0.104, 0.082, 0.0, 0.004),
    ]
    skin_prim.add_lofted_tube(
        waist_profiles, 28,
        lambda pos, tu, tv: ((1, 2 if tv > 0.6 else 0, 0, 0), (0.65, 0.35, 0.0, 0.0)),
        uv_box=(0.08, 0.65, 0.25, 0.76)
    )

    # Light-Blue Futuristic Crop Top (Chest bone 2 + Spine 1) with center star UV aligned to front
    top_profiles = [
        (1.085, 0.108, 0.086, 0.0, 0.004),
        (1.165, 0.128, 0.104, 0.0, 0.014),
        (1.240, 0.136, 0.106, 0.0, 0.012),
        (1.310, 0.132, 0.092, 0.0, 0.004),
        (1.355, 0.072, 0.062, 0.0, 0.002),
    ]
    outfit_prim.add_lofted_tube(
        top_profiles, 36,
        lambda pos, tu, tv: ((2, 1 if tv < 0.35 else 3, 0, 0), (0.80, 0.20, 0.0, 0.0)),
        uv_box=(0.0, 0.04, 1.0, 0.48), close_caps=True
    )

    # Flared Pleated Skirt with White Trim Band (Skirt bone 23 + Hips 0)
    # 48 cols + 16 geometric pleats sculpted directly into the 3D surface
    skirt_profiles = [
        (0.625, 0.228, 0.185, 0.0, 0.0),
        (0.680, 0.206, 0.168, 0.0, 0.0),
        (0.755, 0.175, 0.142, 0.0, 0.0),
        (0.835, 0.142, 0.112, 0.0, 0.0),
        (0.895, 0.124, 0.095, 0.0, 0.0),
    ]
    outfit_prim.add_lofted_tube(
        skirt_profiles, 48,
        lambda pos, tu, tv: ((23, 0, 0, 0), (0.75, 0.25, 0.0, 0.0)),
        uv_box=(0.0, 0.50, 1.0, 0.98), close_caps=True,
        radius_mod_fn=lambda tu, tv: 1.0 + 0.048 * math.sin(tu * 32.0 * math.pi) * (1.0 - tv * 0.72)
    )

    # 3D Star Belt Buckle at front center (y=0.895, z=0.104, attached to bone 0 Hips / 23 Skirt)
    star_points = []
    outer_r, inner_r, s_depth = 0.024, 0.010, 0.007
    s_cx, s_cy, s_cz = 0.0, 0.895, 0.104
    for i in range(10):
        ang = math.pi / 2.0 + i * (math.pi / 5.0)
        r = outer_r if (i % 2 == 0) else inner_r
        star_points.append((s_cx + r * math.cos(ang), s_cy + r * math.sin(ang)))
    apex = outfit_prim.add_vertex(
        (s_cx, s_cy, s_cz + s_depth),
        (0.0, 0.0, 1.0),
        (0.50, 0.53),
        (0, 23, 0, 0),
        (0.7, 0.3, 0.0, 0.0)
    )
    base_center = outfit_prim.add_vertex(
        (s_cx, s_cy, s_cz - s_depth * 0.3),
        (0.0, 0.0, -1.0),
        (0.50, 0.53),
        (0, 23, 0, 0),
        (0.7, 0.3, 0.0, 0.0)
    )
    ring_indices = []
    for i, (sx, sy) in enumerate(star_points):
        norm = normalize((sx - s_cx, sy - s_cy, s_depth * 0.5))
        idx = outfit_prim.add_vertex(
            (sx, sy, s_cz),
            norm,
            (0.48 + 0.04 * (sx - s_cx) / outer_r, 0.53 + 0.04 * (sy - s_cy) / outer_r),
            (0, 23, 0, 0),
            (0.7, 0.3, 0.0, 0.0)
        )
        ring_indices.append(idx)
    for i in range(10):
        i_next = (i + 1) % 10
        outfit_prim.indices.extend([apex, ring_indices[i], ring_indices[i_next]])
        outfit_prim.indices.extend([base_center, ring_indices[i_next], ring_indices[i]])

    # ------------------------------------------------------------------
    # D. ARTICULATED ARMS + HANDS + 5 FINGERS EACH
    # ------------------------------------------------------------------
    for is_left in (True, False):
        sgn = 1.0 if is_left else -1.0
        b_sh = 8 if is_left else 12
        b_ua = 9 if is_left else 13
        b_fa = 10 if is_left else 14
        b_hd = 11 if is_left else 15

        # Sheer Puff Sleeve Upper Arm (from Shoulder x=+-0.15,y=1.30 down to Elbow x=+-0.205,y=1.065)
        ua_profiles = [
            (1.065, 0.036, 0.036, sgn * 0.205, 0.010),
            (1.135, 0.044, 0.044, sgn * 0.188, 0.008),
            (1.225, 0.048, 0.048, sgn * 0.168, 0.004),
            (1.300, 0.046, 0.046, sgn * 0.150, 0.000),
            (1.330, 0.036, 0.036, sgn * 0.132, 0.000),
        ]
        outfit_prim.add_lofted_tube(
            ua_profiles, 16,
            lambda pos, tu, tv, u=b_ua, s=b_sh, f=b_fa: (
                (u, s if tv > 0.7 else f, 0, 0),
                (0.75, 0.25, 0.0, 0.0)
            ),
            uv_box=(0.0, 0.12, 0.4, 0.35), close_caps=True
        )

        # Forearm (Elbow y=1.065 -> Wrist y=0.855)
        fa_profiles = [
            (0.855, 0.025, 0.023, sgn * 0.245, 0.030),
            (0.930, 0.029, 0.028, sgn * 0.230, 0.024),
            (1.005, 0.034, 0.032, sgn * 0.216, 0.016),
            (1.065, 0.034, 0.034, sgn * 0.205, 0.010),
        ]
        skin_prim.add_lofted_tube(
            fa_profiles, 14,
            lambda pos, tu, tv, f=b_fa, u=b_ua, h=b_hd: (
                (f, u if tv > 0.7 else h, 0, 0),
                (0.75, 0.25, 0.0, 0.0)
            ),
            uv_box=(0.08, 0.65, 0.25, 0.76), close_caps=True
        )

        # Palm (Wrist y=0.855 -> Knuckles y=0.790)
        palm_profiles = [
            (0.792, 0.027, 0.013, sgn * 0.250, 0.036),
            (0.825, 0.029, 0.015, sgn * 0.248, 0.034),
            (0.858, 0.024, 0.016, sgn * 0.245, 0.030),
        ]
        skin_prim.add_lofted_tube(
            palm_profiles, 12,
            lambda pos, tu, tv, h=b_hd: ((h, 0, 0, 0), (1.0, 0.0, 0.0, 0.0)),
            uv_box=(0.08, 0.65, 0.25, 0.76), close_caps=True
        )

        # 5 Sculpted Fingers (Thumb + Index + Middle + Ring + Pinky)
        fingers = [
            # (len, rad, offset_z, offset_x_extra, y_start)
            (0.042, 0.0072,  0.022, -sgn * 0.016, 0.832),  # Thumb
            (0.056, 0.0062,  0.014,  sgn * 0.002, 0.792),  # Index
            (0.062, 0.0064,  0.004,  sgn * 0.003, 0.790),  # Middle
            (0.056, 0.0060, -0.007,  sgn * 0.002, 0.792),  # Ring
            (0.044, 0.0052, -0.016,  sgn * 0.000, 0.795),  # Pinky
        ]
        for flen, frad, fz, fx, fy in fingers:
            cx = sgn * 0.250 + fx
            cz = 0.036 + fz
            f_profiles = [
                (fy - flen, frad * 0.75, frad * 0.75, cx + sgn * 0.002, cz),
                (fy - flen * 0.5, frad * 0.92, frad * 0.92, cx + sgn * 0.001, cz),
                (fy, frad, frad, cx, cz),
            ]
            skin_prim.add_lofted_tube(
                f_profiles, 8,
                lambda pos, tu, tv, h=b_hd: ((h, 0, 0, 0), (1.0, 0.0, 0.0, 0.0)),
                uv_box=(0.1, 0.68, 0.2, 0.74), close_caps=True
            )

    # ------------------------------------------------------------------
    # E. LEGS (THIGHS, KNEES, CALVES) & FUTURISTIC SNEAKERS/FEET
    # ------------------------------------------------------------------
    for is_left in (True, False):
        sgn = 1.0 if is_left else -1.0
        b_th = 16 if is_left else 19
        b_sh = 17 if is_left else 20
        b_ft = 18 if is_left else 21
        lx = sgn * 0.086

        # Thigh + Knee + Calf (y=0.840 down to Ankle y=0.105)
        leg_profiles = [
            (0.105, 0.033, 0.034, lx, 0.008),   # Ankle
            (0.240, 0.048, 0.050, lx, 0.002),   # Mid-calf
            (0.350, 0.052, 0.054, lx, 0.004),   # Upper-calf
            (0.455, 0.048, 0.050, lx, 0.008),   # Knee
            (0.620, 0.062, 0.064, lx, 0.006),   # Mid-thigh
            (0.760, 0.072, 0.074, lx, 0.002),   # Upper-thigh
            (0.845, 0.074, 0.074, lx, 0.000),   # Hip socket
        ]

        def leg_j(pos, tu, tv, th=b_th, sh=b_sh, ft=b_ft):
            y = pos[1]
            if y >= 0.48:
                return (th, 0, 0, 0), (1.0, 0.0, 0.0, 0.0)
            elif y >= 0.42:
                t = (y - 0.42) / 0.06
                return (th, sh, 0, 0), (t, 1.0 - t, 0.0, 0.0)
            elif y >= 0.14:
                return (sh, 0, 0, 0), (1.0, 0.0, 0.0, 0.0)
            else:
                return (sh, ft, 0, 0), (0.6, 0.4, 0.0, 0.0)

        skin_prim.add_lofted_tube(
            leg_profiles, 18, leg_j,
            uv_box=(0.08, 0.65, 0.25, 0.76), close_caps=True
        )

        # Sporty Futuristic Sneaker / Foot standing cleanly on floor y=0.000
        shoe_profiles = [
            (0.000, 0.050, 0.105, lx, 0.042),   # Flat sole bottom at y=0
            (0.025, 0.051, 0.106, lx, 0.042),   # Glowing cyan midsole top
            (0.065, 0.046, 0.092, lx, 0.032),   # Instep / laces
            (0.110, 0.040, 0.044, lx, 0.010),   # Ankle collar
        ]
        shoes_prim.add_lofted_tube(
            shoe_profiles, 18,
            lambda pos, tu, tv, ft=b_ft, sh=b_sh: (
                (ft, sh if tv > 0.75 else ft, 0, 0),
                (0.85, 0.15, 0.0, 0.0)
            ),
            uv_box=(0.05, 0.05, 0.95, 0.95), close_caps=True
        )

    return [skin_prim, outfit_prim, hair_prim, shoes_prim]


# ==============================================================================
# 5. Animation Clip Generator (Idle, Walk, Talk, Happy, Thinking)
# ==============================================================================

def euler_xyz_to_quat(rx_deg, ry_deg, rz_deg):
    rx = math.radians(rx_deg) * 0.5
    ry = math.radians(ry_deg) * 0.5
    rz = math.radians(rz_deg) * 0.5
    cx, sx = math.cos(rx), math.sin(rx)
    cy, sy = math.cos(ry), math.sin(ry)
    cz, sz = math.cos(rz), math.sin(rz)
    # q = qz * qy * qx
    w = cx * cy * cz + sx * sy * sz
    x = sx * cy * cz - cx * sy * sz
    y = cx * sy * cz + sx * cy * sz
    z = cx * cy * sz - sx * sy * cz
    return (x, y, z, w)


def build_animations_data():
    # Each clip: (name, duration_sec, keyframes_fn)
    # Returns list of dicts ready for GLTF animation packing
    clips = []

    def make_clip(name, duration, steps, pose_fn):
        times = [duration * (i / steps) for i in range(steps + 1)]
        tracks = {}  # (bone_idx, path) -> list of values
        for t in times:
            frame = pose_fn(t / duration)
            for key, val in frame.items():
                tracks.setdefault(key, []).append(val)
        return {"name": name, "times": times, "tracks": tracks}

    # Idle
    clips.append(make_clip("Idle", 4.0, 16, lambda u: {
        (0, "translation"): (0.0, 0.880 + 0.008 * math.sin(u * 2 * math.pi), 0.0),
        (2, "rotation"): euler_xyz_to_quat(0.0, 0.0, 1.8 * math.sin(u * 2 * math.pi)),
        (4, "rotation"): euler_xyz_to_quat(1.8 * math.sin(u * 2 * math.pi), 3.0 * math.cos(u * 2 * math.pi), 0.0),
        (9, "rotation"): euler_xyz_to_quat(6.0, 0.0, 8.0 + 2.0 * math.sin(u * 2 * math.pi)),
        (13, "rotation"): euler_xyz_to_quat(6.0, 0.0, -8.0 - 2.0 * math.sin(u * 2 * math.pi)),
    }))

    # Walk
    clips.append(make_clip("Walk", 1.2, 16, lambda u: (
        lambda ph: {
            (0, "translation"): (0.0, 0.880 + 0.025 * abs(math.sin(ph)), 0.0),
            (16, "rotation"): euler_xyz_to_quat(-24.0 * math.sin(ph), 0.0, 0.0),
            (17, "rotation"): euler_xyz_to_quat(max(0.0, 32.0 * math.sin(ph + 0.6)), 0.0, 0.0),
            (19, "rotation"): euler_xyz_to_quat(24.0 * math.sin(ph), 0.0, 0.0),
            (20, "rotation"): euler_xyz_to_quat(max(0.0, -32.0 * math.sin(ph + 0.6)), 0.0, 0.0),
            (9, "rotation"): euler_xyz_to_quat(18.0 * math.sin(ph), 0.0, 6.0),
            (13, "rotation"): euler_xyz_to_quat(-18.0 * math.sin(ph), 0.0, -6.0),
            (2, "rotation"): euler_xyz_to_quat(2.0, 5.0 * math.sin(ph), 0.0),
        }
    )(u * 2 * math.pi)))

    # Talk
    clips.append(make_clip("Talk", 2.0, 16, lambda u: {
        (4, "rotation"): euler_xyz_to_quat(4.0 * math.sin(u * 4 * math.pi), 5.0 * math.cos(u * 2 * math.pi), 2.5 * math.sin(u * 2 * math.pi)),
        (9, "rotation"): euler_xyz_to_quat(-22.0 + 10.0 * math.sin(u * 2 * math.pi), 0.0, 14.0),
        (10, "rotation"): euler_xyz_to_quat(-48.0 + 12.0 * math.cos(u * 2 * math.pi), 0.0, 0.0),
        (13, "rotation"): euler_xyz_to_quat(-26.0 - 10.0 * math.sin(u * 2 * math.pi), 0.0, -14.0),
        (14, "rotation"): euler_xyz_to_quat(-52.0, 0.0, 0.0),
    }))

    # Happy
    clips.append(make_clip("Happy", 2.0, 16, lambda u: {
        (0, "translation"): (0.0, 0.880 + 0.020 * abs(math.sin(u * 4 * math.pi)), 0.0),
        (4, "rotation"): euler_xyz_to_quat(-4.0, 6.0 * math.sin(u * 2 * math.pi), 6.0 * math.cos(u * 2 * math.pi)),
        (9, "rotation"): euler_xyz_to_quat(-48.0 + 15.0 * math.sin(u * 4 * math.pi), 0.0, 26.0),
        (13, "rotation"): euler_xyz_to_quat(-48.0 - 15.0 * math.sin(u * 4 * math.pi), 0.0, -26.0),
    }))

    # Thinking
    clips.append(make_clip("Thinking", 3.0, 12, lambda u: {
        (4, "rotation"): euler_xyz_to_quat(-7.0, 10.0 + 3.0 * math.sin(u * 2 * math.pi), -7.0),
        (13, "rotation"): euler_xyz_to_quat(-42.0, 0.0, -12.0),
        (14, "rotation"): euler_xyz_to_quat(-92.0, 0.0, 0.0),
    }))

    return clips


# ==============================================================================
# 6. GLB 2.0 Binary Serializer
# ==============================================================================

def pack_glb(out_glb_path, tex_out_dir):
    os.makedirs(os.path.dirname(out_glb_path), exist_ok=True)
    os.makedirs(tex_out_dir, exist_ok=True)

    # 1. Load high-resolution extracted PBR textures from disk (or fallback) + embed inside GLB
    tex_names = ["tara_face_skin.png", "tara_outfit.png", "tara_hair.png", "tara_shoes.png"]
    fallback_builders = [build_face_skin_png, build_outfit_png, build_hair_png, build_shoes_png]
    tex_specs = []
    for fname, fb_fn in zip(tex_names, fallback_builders):
        fpath = os.path.join(tex_out_dir, fname)
        if os.path.exists(fpath):
            with open(fpath, "rb") as f:
                data = f.read()
        else:
            data = fb_fn()
            with open(fpath, "wb") as f:
                f.write(data)
        tex_specs.append((fname, data))

    bin_buf = bytearray()
    buffer_views = []
    accessors = []

    def append_bytes(data, target=None, align=4):
        while len(bin_buf) % align != 0:
            bin_buf.append(0)
        offset = len(bin_buf)
        bin_buf.extend(data)
        bv = {"buffer": 0, "byteOffset": offset, "byteLength": len(data)}
        if target is not None:
            bv["target"] = target
        bv_idx = len(buffer_views)
        buffer_views.append(bv)
        return bv_idx

    def add_accessor(bv_idx, comp_type, count, acc_type, min_v=None, max_v=None):
        acc = {
            "bufferView": bv_idx,
            "componentType": comp_type,
            "count": count,
            "type": acc_type,
        }
        if min_v is not None:
            acc["min"] = min_v
        if max_v is not None:
            acc["max"] = max_v
        idx = len(accessors)
        accessors.append(acc)
        return idx

    # Embed PNG images
    images_json = []
    textures_json = []
    for i, (fname, data) in enumerate(tex_specs):
        bv_idx = append_bytes(data)
        images_json.append({"bufferView": bv_idx, "mimeType": "image/png", "name": fname})
        textures_json.append({"sampler": 0, "source": i})

    materials_json = [
        {
            "name": "TARA_Face_Skin",
            "pbrMetallicRoughness": {
                "baseColorTexture": {"index": 0},
                "metallicFactor": 0.02,
                "roughnessFactor": 0.62,
            },
            "doubleSided": True,
        },
        {
            "name": "TARA_LightBlue_Outfit",
            "pbrMetallicRoughness": {
                "baseColorTexture": {"index": 1},
                "metallicFactor": 0.14,
                "roughnessFactor": 0.38,
            },
            "doubleSided": True,
        },
        {
            "name": "TARA_Silky_Hair",
            "pbrMetallicRoughness": {
                "baseColorTexture": {"index": 2},
                "metallicFactor": 0.08,
                "roughnessFactor": 0.42,
            },
            "doubleSided": True,
        },
        {
            "name": "TARA_Sneakers",
            "pbrMetallicRoughness": {
                "baseColorTexture": {"index": 3},
                "metallicFactor": 0.10,
                "roughnessFactor": 0.48,
            },
            "doubleSided": True,
        },
    ]

    # 2. Build character primitives
    primitives = build_character_primitives()
    gltf_primitives = []
    morph_target_names = primitives[0].morph_names

    for prim in primitives:
        if not prim.positions:
            continue
        # Pack POSITION (VEC3 float32)
        pos_raw = struct.pack("<" + "f" * (len(prim.positions) * 3), *[c for p in prim.positions for c in p])
        xs = [p[0] for p in prim.positions]
        ys = [p[1] for p in prim.positions]
        zs = [p[2] for p in prim.positions]
        pos_acc = add_accessor(
            append_bytes(pos_raw, target=34962),
            5126, len(prim.positions), "VEC3",
            [min(xs), min(ys), min(zs)],
            [max(xs), max(ys), max(zs)],
        )

        # NORMAL (VEC3 float32)
        n_raw = struct.pack("<" + "f" * (len(prim.normals) * 3), *[c for n in prim.normals for c in n])
        norm_acc = add_accessor(append_bytes(n_raw, target=34962), 5126, len(prim.normals), "VEC3")

        # TEXCOORD_0 (VEC2 float32)
        uv_raw = struct.pack("<" + "f" * (len(prim.uvs) * 2), *[c for u in prim.uvs for c in u])
        uv_acc = add_accessor(append_bytes(uv_raw, target=34962), 5126, len(prim.uvs), "VEC2")

        # JOINTS_0 (VEC4 uint8 = 5121)
        j_raw = struct.pack("<" + "B" * (len(prim.joints) * 4), *[c for j in prim.joints for c in j])
        j_acc = add_accessor(append_bytes(j_raw, target=34962), 5121, len(prim.joints), "VEC4")

        # WEIGHTS_0 (VEC4 float32 = 5126)
        w_raw = struct.pack("<" + "f" * (len(prim.weights) * 4), *[c for w in prim.weights for c in w])
        w_acc = add_accessor(append_bytes(w_raw, target=34962), 5126, len(prim.weights), "VEC4")

        # INDICES (SCALAR uint32 = 5125)
        idx_raw = struct.pack("<" + "I" * len(prim.indices), *prim.indices)
        idx_acc = add_accessor(append_bytes(idx_raw, target=34963), 5125, len(prim.indices), "SCALAR")

        prim_dict = {
            "attributes": {
                "POSITION": pos_acc,
                "NORMAL": norm_acc,
                "TEXCOORD_0": uv_acc,
                "JOINTS_0": j_acc,
                "WEIGHTS_0": w_acc,
            },
            "indices": idx_acc,
            "material": prim.material_idx,
        }

        if prim.has_morphs and prim.morph_deltas:
            targets_list = []
            for m_deltas in prim.morph_deltas:
                m_raw = struct.pack("<" + "f" * (len(m_deltas) * 3), *[c for d in m_deltas for c in d])
                mxs = [d[0] for d in m_deltas]
                mys = [d[1] for d in m_deltas]
                mzs = [d[2] for d in m_deltas]
                m_acc = add_accessor(
                    append_bytes(m_raw, target=34962),
                    5126, len(m_deltas), "VEC3",
                    [min(mxs), min(mys), min(mzs)],
                    [max(mxs), max(mys), max(mzs)],
                )
                targets_list.append({"POSITION": m_acc})
            prim_dict["targets"] = targets_list

        gltf_primitives.append(prim_dict)

    # 3. Skeleton Nodes & Inverse Bind Matrices
    world_positions = compute_bone_world_positions()
    ibm_floats = []
    for wx, wy, wz in world_positions:
        ibm_floats.extend(mat_translate(-wx, -wy, -wz))
    ibm_raw = struct.pack("<" + "f" * len(ibm_floats), *ibm_floats)
    ibm_acc = add_accessor(append_bytes(ibm_raw), 5126, len(BONES), "MAT4")

    # Nodes: 0..23 = Bones, 24 = CharacterMesh, 25 = TaraRoot
    nodes_json = []
    children_map = {i: [] for i in range(len(BONES))}
    for i, (_, parent, _) in enumerate(BONES):
        if parent >= 0:
            children_map[parent].append(i)

    for i, (bname, _, rel) in enumerate(BONES):
        n = {
            "name": bname,
            "translation": [float(rel[0]), float(rel[1]), float(rel[2])],
        }
        if children_map[i]:
            n["children"] = children_map[i]
        nodes_json.append(n)

    mesh_node_idx = len(nodes_json)
    nodes_json.append({
        "name": "TARA_Body_Mesh",
        "mesh": 0,
        "skin": 0,
    })

    root_node_idx = len(nodes_json)
    nodes_json.append({
        "name": "TARA_Root",
        "children": [0, mesh_node_idx],
    })

    skins_json = [
        {
            "name": "TARA_Humanoid_Rig",
            "inverseBindMatrices": ibm_acc,
            "skeleton": 0,
            "joints": list(range(len(BONES))),
        }
    ]

    # 4. Animations
    clips = build_animations_data()
    animations_json = []
    for clip in clips:
        times = clip["times"]
        t_raw = struct.pack("<" + "f" * len(times), *times)
        t_acc = add_accessor(append_bytes(t_raw), 5126, len(times), "SCALAR", [min(times)], [max(times)])

        samplers = []
        channels = []
        for (bone_idx, path), vals in clip["tracks"].items():
            comp_type = "VEC3" if path == "translation" else "VEC4"
            flat = [c for v in vals for c in v]
            v_raw = struct.pack("<" + "f" * len(flat), *flat)
            v_acc = add_accessor(append_bytes(v_raw), 5126, len(vals), comp_type)
            s_idx = len(samplers)
            samplers.append({"input": t_acc, "interpolation": "LINEAR", "output": v_acc})
            channels.append({"sampler": s_idx, "target": {"node": bone_idx, "path": path}})
        animations_json.append({
            "name": clip["name"],
            "samplers": samplers,
            "channels": channels,
        })

    # Pad binary buffer to 4 bytes
    while len(bin_buf) % 4 != 0:
        bin_buf.append(0)

    gltf = {
        "asset": {
            "version": "2.0",
            "generator": "TARA AI Procedural 3D Rigged Character Builder",
        },
        "scene": 0,
        "scenes": [{"name": "TARA_Stage", "nodes": [root_node_idx]}],
        "nodes": nodes_json,
        "meshes": [
            {
                "name": "TARA_Character",
                "primitives": gltf_primitives,
                "weights": [0.0] * len(morph_target_names),
                "extras": {"targetNames": morph_target_names},
            }
        ],
        "skins": skins_json,
        "animations": animations_json,
        "samplers": [{"magFilter": 9729, "minFilter": 9987, "wrapS": 10497, "wrapT": 10497}],
        "images": images_json,
        "textures": textures_json,
        "materials": materials_json,
        "accessors": accessors,
        "bufferViews": buffer_views,
        "buffers": [{"byteLength": len(bin_buf)}],
    }

    json_bytes = json.dumps(gltf, separators=(",", ":")).encode("utf-8")
    while len(json_bytes) % 4 != 0:
        json_bytes += b" "

    total_length = 12 + 8 + len(json_bytes) + 8 + len(bin_buf)
    header = struct.pack("<III", 0x46546C67, 2, total_length)
    json_chunk_hdr = struct.pack("<II", len(json_bytes), 0x4E4F534A)
    bin_chunk_hdr = struct.pack("<II", len(bin_buf), 0x004E4942)

    with open(out_glb_path, "wb") as f:
        f.write(header)
        f.write(json_chunk_hdr)
        f.write(json_bytes)
        f.write(bin_chunk_hdr)
        f.write(bin_buf)

    total_verts = sum(len(p.positions) for p in primitives)
    total_tris = sum(len(p.indices) // 3 for p in primitives)
    print(f"Generated {out_glb_path} ({total_length} bytes): {len(gltf_primitives)} primitives, {total_verts} verts, {total_tris} tris, {len(BONES)} bones, {len(morph_target_names)} morphs, {len(animations_json)} clips")


if __name__ == "__main__":
    pack_glb(
        out_glb_path="app/src/main/assets/models/tara_avatar.glb",
        tex_out_dir="app/src/main/assets/models/textures",
    )
