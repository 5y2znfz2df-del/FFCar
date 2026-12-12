"""预演 FFCar 的液态玻璃效果（第二版）。

第一版结论：玻璃结构对了，但染色太重（像白卡片）、背景太平（看不到折射）。
这一版：
  - 降低染色，让背景透出来
  - 背景加网格 + 色块，用来肉眼验证"折射有没有把线掰弯"
  - 高光/内阴影收细，贴近 iOS 26 的观感
"""

import math
from PIL import Image, ImageDraw, ImageFilter


def wallpaper(w, h):
    im = Image.new("RGB", (w, h))
    d = ImageDraw.Draw(im)
    for y in range(h):
        t = y / h
        r = int(206 + (138 - 206) * t)
        g = int(228 + (182 - 228) * t)
        b = int(238 + (226 - 238) * t)
        d.line([(0, y), (w, y)], fill=(r, g, b))

    # 大色块（模糊掉，模拟壁纸里的柔和色团）
    blobs = [
        (w * 0.18, h * 0.15, 150, (255, 250, 235), 90),
        (w * 0.72, h * 0.22, 190, (120, 168, 232), 80),
        (w * 0.60, h * 0.95, 210, (96, 150, 220), 70),
        (w * 0.92, h * 0.55, 140, (255, 236, 210), 55),
    ]
    for cx, cy, rad, color, alpha in blobs:
        layer = Image.new("L", (w, h), 0)
        ImageDraw.Draw(layer).ellipse(
            [cx - rad, cy - rad, cx + rad, cy + rad], fill=alpha
        )
        layer = layer.filter(ImageFilter.GaussianBlur(46))
        im = Image.composite(Image.new("RGB", (w, h), color), im, layer)

    # 网格（验证折射用：直线被掰弯才看得出来）
    g = Image.new("RGBA", (w, h), (0, 0, 0, 0))
    gd = ImageDraw.Draw(g)
    for x in range(0, w, 40):
        gd.line([(x, 0), (x, h)], fill=(255, 255, 255, 120), width=2)
    for y in range(0, h, 40):
        gd.line([(0, y), (w, y)], fill=(255, 255, 255, 120), width=2)
    # 几条深色线，弯了更明显
    for x in range(20, w, 120):
        gd.line([(x, 0), (x, h)], fill=(40, 70, 110, 150), width=3)
    im = Image.alpha_composite(im.convert("RGBA"), g).convert("RGB")
    return im


def box_blur_fast(img, radius):
    w, h = img.size
    f = 4
    small = img.resize((max(1, w // f), max(1, h // f)), Image.BILINEAR)
    small = small.filter(ImageFilter.GaussianBlur(max(0.5, radius / f)))
    return small.resize((w, h), Image.BILINEAR)


def sd_round_rect(px, py, hx, hy, r):
    qx = abs(px) - hx + r
    qy = abs(py) - hy + r
    return math.hypot(max(qx, 0.0), max(qy, 0.0)) + min(max(qx, qy), 0.0) - r


def glass_panel(bg_blur, rect, radius, bezel, thickness, tint, tint_amount, hi=255):
    x0, y0, x1, y1 = rect
    w, h = x1 - x0, y1 - y0
    hx, hy = w / 2.0, h / 2.0
    out = Image.new("RGBA", (w, h), (0, 0, 0, 0))
    px = out.load()
    src = bg_blur.load()

    for y in range(h):
        for x in range(w):
            lx, ly = x + 0.5 - hx, y + 0.5 - hy
            d = sd_round_rect(lx, ly, hx, hy, radius)
            if d > 0.5:
                continue
            inward = -d
            band = min(1.0, max(0.0, inward / bezel))
            edge = 1.0 - band

            # 折射位移：有界衰减。原来用 1/sqrt(1-u^4) 会在边缘爆到上千像素，
            # 整条边被 clamp 成一片白雾 —— 改成抛物线衰减，最大位移可控。
            t2 = (1.0 - band) * (1.0 - band)
            shift = thickness * 0.75 * t2
            gx = lx / max(hx, 1.0)
            gy = ly / max(hy, 1.0)
            gl = math.hypot(gx, gy) or 1.0
            gx, gy = gx / gl, gy / gl
            # 向外取样本：边缘像厚玻璃斜面，把外面的内容"吸"进来
            sx = min(w - 1, max(0, int(round(x + gx * shift + x0))))
            sy = min(h - 1, max(0, int(round(y + gy * shift + y0))))
            r, g, b = src[sx, sy][:3]

            # 染色：轻一点，让背景透出来
            r = int(r * (1 - tint_amount) + tint[0] * tint_amount)
            g = int(g * (1 - tint_amount) + tint[1] * tint_amount)
            b = int(b * (1 - tint_amount) + tint[2] * tint_amount)
            # 玻璃会稍微提亮一点（iOS 26 的观感）
            r = min(255, r + 8)
            g = min(255, g + 9)
            b = min(255, b + 10)

            # 边缘高光（左上方向）
            if edge > 0:
                lx_n, ly_n = -0.62, -0.78
                align = max(0.0, gx * lx_n + gy * ly_n)
                spec = (align ** 2) * (edge ** 2.2) * 0.62
                r = min(255, int(r + 255 * spec))
                g = min(255, int(g + 255 * spec))
                b = min(255, int(b + 255 * spec))

            # 内阴影（右下，做厚度）
            if inward < 2.5 and (gx * 0.62 + gy * 0.78) > 0:
                k = (1.0 - inward / 2.5) * 0.22
                r = int(r * (1 - k))
                g = int(g * (1 - k))
                b = int(b * (1 - k))

            # 顶部细亮线
            if ly < 0 and inward < 2.2:
                rim = (1.0 - inward / 2.2) * 0.55
                r = min(255, int(r + 130 * rim))
                g = min(255, int(g + 138 * rim))
                b = min(255, int(b + 148 * rim))

            a = 255 if d <= -1.0 else max(0, min(255, int(255 * (1.0 + d))))
            px[x, y] = (r, g, b, a)
    return out


def main():
    W, H = 800, 480
    bg = wallpaper(W, H)
    bg_blur = box_blur_fast(bg, 11)
    canvas = bg.convert("RGBA")

    # 左：侧边栏玻璃（整条）
    canvas.alpha_composite(
        glass_panel(bg_blur, (0, 0, 76, H), 0, 20, 44, (255, 255, 255), 0.10), (0, 0)
    )

    # 两张白玻璃卡片：染色轻，能看见背后的网格被模糊 + 边缘被掰弯
    for rect in [(104, 56, 776, 212), (104, 236, 776, 432)]:
        canvas.alpha_composite(
            glass_panel(bg_blur, rect, 26, 20, 44, (255, 255, 255), 0.26), (rect[0], rect[1])
        )

    canvas.convert("RGB").save("tools/preview-glass.png")

    # 单独放大一块边缘，方便看折射
    crop = canvas.crop((96, 48, 340, 232)).resize((488, 368), Image.NEAREST)
    crop.convert("RGB").save("tools/preview-glass-edge.png")
    print("已输出 tools/preview-glass.png 和 tools/preview-glass-edge.png")


if __name__ == "__main__":
    main()
