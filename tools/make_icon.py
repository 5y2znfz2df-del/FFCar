"""生成 FFCar 的启动图标（各密度）。

造型照 CarPlay 的感觉：蓝色渐变圆角方块 + 白色车 + 播放三角。
全部自己画，不使用 Apple 的任何原始素材（避免把商标资源塞进 MIT 仓库）。
"""

import os
from PIL import Image, ImageDraw

BASE = 1024
OUT = os.path.join(os.path.dirname(os.path.dirname(os.path.abspath(__file__))),
                   "app", "src", "main", "res")

# mdpi=48, hdpi=72, xhdpi=96, xxhdpi=144, xxxhdpi=192
DENSITIES = {
    "mipmap-mdpi": 48,
    "mipmap-hdpi": 72,
    "mipmap-xhdpi": 96,
    "mipmap-xxhdpi": 144,
    "mipmap-xxxhdpi": 192,
}


def rounded_mask(size, radius):
    m = Image.new("L", (size, size), 0)
    ImageDraw.Draw(m).rounded_rectangle([0, 0, size - 1, size - 1], radius=radius, fill=255)
    return m


def make(size=BASE):
    # 竖向渐变底
    grad = Image.new("RGB", (size, size))
    d = ImageDraw.Draw(grad)
    top = (58, 168, 245)
    bot = (22, 108, 214)
    for y in range(size):
        t = y / (size - 1)
        c = tuple(int(top[i] + (bot[i] - top[i]) * t) for i in range(3))
        d.line([(0, y), (size, y)], fill=c)

    # 顶部一层柔光，避免死板
    glow = Image.new("L", (size, size), 0)
    ImageDraw.Draw(glow).ellipse(
        [-size * 0.25, -size * 0.55, size * 0.85, size * 0.45], fill=110)
    grad = Image.composite(Image.new("RGB", (size, size), (255, 255, 255)), grad, glow)

    img = grad.convert("RGBA")
    d = ImageDraw.Draw(img)

    # 车（正面视角：车身 + 车顶 + 两个轮子）
    u = size / 100.0
    body = [26 * u, 52 * u, 74 * u, 74 * u]
    d.rounded_rectangle(body, radius=7 * u, fill=(255, 255, 255, 255))
    roof = [33 * u, 36 * u, 67 * u, 58 * u]
    d.rounded_rectangle(roof, radius=9 * u, fill=(255, 255, 255, 255))
    # 车窗（挖成蓝的，看着像玻璃）
    win = [37 * u, 41 * u, 63 * u, 55 * u]
    d.rounded_rectangle(win, radius=5 * u, fill=(46, 118, 208, 255))
    # 轮子
    d.rounded_rectangle([30 * u, 72 * u, 40 * u, 80 * u], radius=3 * u, fill=(255, 255, 255, 255))
    d.rounded_rectangle([60 * u, 72 * u, 70 * u, 80 * u], radius=3 * u, fill=(255, 255, 255, 255))

    # 播放三角（放在车身上，代表 CarPlay）
    tri = [(47 * u, 58 * u), (47 * u, 70 * u), (58 * u, 64 * u)]
    # 用蓝色镂空，让三角在白色车身上显出来
    d.polygon(tri, fill=(36, 132, 220, 255))

    # 圆角裁切
    img.putalpha(rounded_mask(size, int(size * 0.225)))
    return img


def main():
    big = make(BASE)
    for folder, px in DENSITIES.items():
        path = os.path.join(OUT, folder)
        os.makedirs(path, exist_ok=True)
        big.resize((px, px), Image.LANCZOS).save(os.path.join(path, "ic_launcher.png"))
        print(f"  {folder}/ic_launcher.png  {px}x{px}")

    # 预览图（仓库里给人看的）
    preview_dir = os.path.join(os.path.dirname(os.path.dirname(os.path.abspath(__file__))), "docs")
    os.makedirs(preview_dir, exist_ok=True)
    big.resize((256, 256), Image.LANCZOS).save(os.path.join(preview_dir, "icon.png"))
    print("  docs/icon.png  256x256")


if __name__ == "__main__":
    main()
