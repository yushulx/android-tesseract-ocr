import math
import random
from PIL import Image, ImageDraw, ImageFilter, ImageFont

random.seed(7)

FONT_DIR = "C:/Windows/Fonts/"
MONO = FONT_DIR + "consola.ttf"
MONO_BOLD = FONT_DIR + "consolab.ttf"
SANS_BOLD = FONT_DIR + "segoeuib.ttf"

SCALE = 1.5


def make_desk(w, h):
    """Dark wooden desk with a soft light falloff."""
    top = (58, 45, 36)
    bottom = (28, 21, 17)
    img = Image.new("RGB", (w, h))
    px = img.load()
    for y in range(h):
        t = y / (h - 1)
        r = int(top[0] + (bottom[0] - top[0]) * t)
        g = int(top[1] + (bottom[1] - top[1]) * t)
        b = int(top[2] + (bottom[2] - top[2]) * t)
        for x in range(w):
            px[x, y] = (r, g, b)
    # Wood grain streaks.
    draw = ImageDraw.Draw(img, "RGBA")
    for _ in range(160):
        y = random.randint(0, h)
        alpha = random.randint(4, 14)
        draw.line([(0, y), (w, y + random.randint(-6, 6))],
                  fill=(20, 12, 8, alpha), width=random.randint(1, 3))
    # Vignette.
    vignette = Image.new("L", (w, h), 0)
    vd = ImageDraw.Draw(vignette)
    vd.ellipse([-w * 0.15, -h * 0.15, w * 1.15, h * 1.15], fill=255)
    vignette = vignette.filter(ImageFilter.GaussianBlur(w * 0.08))
    dark = Image.new("RGB", (w, h), (0, 0, 0))
    img = Image.composite(img, Image.blend(img, dark, 0.45), vignette)
    return img


def receipt_text(draw, x, y, text, font, fill=(32, 30, 28)):
    draw.text((x, y), text, font=font, fill=fill)


def make_receipt():
    w, h = int(760 * SCALE), int(770 * SCALE)
    paper = Image.new("RGB", (w, h), (252, 250, 245))
    draw = ImageDraw.Draw(paper)

    # Paper shading so it does not look like a flat white rectangle.
    for y in range(h):
        t = y / h
        shade = int(252 - 10 * t)
        if y < h * 0.04:
            shade -= 4
        draw.line([(0, y), (w, y)], fill=(shade, shade - 2, shade - 7))

    f_title = ImageFont.truetype(SANS_BOLD, int(40 * SCALE))
    f_sub = ImageFont.truetype(MONO, int(20 * SCALE))
    f_item = ImageFont.truetype(MONO, int(24 * SCALE))
    f_item_b = ImageFont.truetype(MONO_BOLD, int(24 * SCALE))
    f_total = ImageFont.truetype(MONO_BOLD, int(30 * SCALE))

    m = 64 * SCALE
    y = 70 * SCALE
    draw.text((w / 2, y), "BLUE BOTTLE COFFEE", font=f_title,
              fill=(28, 26, 24), anchor="ma")
    y += 62 * SCALE
    for line in ("123 Market Street, San Francisco", "Tel: (415) 555-0134"):
        draw.text((w / 2, y), line, font=f_sub, fill=(70, 66, 60), anchor="ma")
        y += 30 * SCALE

    y += 18 * SCALE

    def dashed(y_pos):
        x = m
        while x < w - m:
            draw.line([(x, y_pos), (x + 12 * SCALE, y_pos)], fill=(150, 146, 138), width=2)
            x += 22 * SCALE

    dashed(y)
    y += 26 * SCALE

    items = [
        ("Latte", "$4.75"),
        ("Cappuccino", "$4.25"),
        ("Butter Croissant", "$3.50"),
        ("Sparkling Water", "$2.25"),
    ]
    for name, price in items:
        draw.text((m, y), name, font=f_item, fill=(34, 32, 30))
        draw.text((w - m, y), price, font=f_item, fill=(34, 32, 30), anchor="ra")
        y += 40 * SCALE

    y += 6 * SCALE
    dashed(y)
    y += 26 * SCALE

    for name, price in (("SUBTOTAL", "$14.75"), ("TAX (8.50%)", "$1.25")):
        draw.text((m, y), name, font=f_item, fill=(50, 47, 43))
        draw.text((w - m, y), price, font=f_item, fill=(50, 47, 43), anchor="ra")
        y += 38 * SCALE

    y += 6 * SCALE
    draw.text((m, y), "TOTAL", font=f_total, fill=(20, 19, 18))
    draw.text((w - m, y), "$16.00", font=f_total, fill=(20, 19, 18), anchor="ra")
    y += 50 * SCALE

    dashed(y)
    y += 26 * SCALE

    for line in ("VISA **** 4021", "Order #A-1042   Server: Maya",
                 "09/14/2026   08:42 AM"):
        draw.text((m, y), line, font=f_sub, fill=(70, 66, 60))
        y += 32 * SCALE

    y += 18 * SCALE
    draw.text((w / 2, y), "Thank you for your visit!", font=f_sub,
              fill=(90, 86, 80), anchor="ma")

    return paper


def add_photo_effects(paper, canvas_size):
    cw, ch = canvas_size
    # Keystone transform: the top edge is slightly narrower than the bottom edge.
    pw, ph = paper.size
    inset = 18
    quad = (inset, 0, 0, ph - 6, pw, ph, pw - inset, 10)
    warped = paper.transform((pw, ph), Image.QUAD, quad, resample=Image.BICUBIC)

    rotated = warped.rotate(-1.6, resample=Image.BICUBIC, expand=True,
                            fillcolor=(250, 248, 243))

    canvas = make_desk(cw, ch)
    x = (cw - rotated.width) // 2
    y = (ch - rotated.height) // 2

    shadow = Image.new("RGBA", (rotated.width + 80, rotated.height + 80), (0, 0, 0, 0))
    sd = ImageDraw.Draw(shadow)
    sd.rectangle([40, 46, rotated.width + 40, rotated.height + 40], fill=(0, 0, 0, 150))
    shadow = shadow.filter(ImageFilter.GaussianBlur(26))
    canvas.paste(shadow, (x - 40, y - 40), shadow)
    canvas.paste(rotated, (x, y))
    return canvas


def make_icon(size):
    img = Image.new("RGBA", (size, size), (0, 0, 0, 0))
    # Vertical Ocean gradient background with rounded corners.
    grad = Image.new("RGB", (1, size))
    gd = ImageDraw.Draw(grad)
    for y in range(size):
        t = y / max(size - 1, 1)
        gd.point((0, y), fill=(int(11 + 9 * t), int(60 + 52 * t), int(74 + 53 * t)))
    grad = grad.resize((size, size))
    mask = Image.new("L", (size, size), 0)
    ImageDraw.Draw(mask).rounded_rectangle([0, 0, size - 1, size - 1],
                                           radius=size // 4, fill=255)
    img.paste(grad, (0, 0), mask)

    d = ImageDraw.Draw(img)
    white = (255, 255, 255, 235)
    # Scan frame corners.
    inset = size * 0.2
    arm = size * 0.13
    lw = max(2, int(size * 0.045))
    for cx, cy, dx, dy in ((inset, inset, 1, 1), (size - inset, inset, -1, 1),
                           (inset, size - inset, 1, -1),
                           (size - inset, size - inset, -1, -1)):
        d.line([(cx, cy), (cx + arm * dx, cy)], fill=white, width=lw)
        d.line([(cx, cy), (cx, cy + arm * dy)], fill=white, width=lw)
    # Text lines inside the frame.
    for i, wf in enumerate((0.42, 0.34, 0.24)):
        ly = size * (0.37 + i * 0.11)
        d.rounded_rectangle([size * 0.3, ly, size * (0.3 + wf), ly + size * 0.045],
                            radius=size * 0.02, fill=white)
    return img


if __name__ == "__main__":
    receipt = make_receipt()
    photo = add_photo_effects(receipt, (1400, 1420))
    photo.save("C:/Users/xiaol/Documents/code/android-tesseract-ocr/app/src/main/assets/samples/receipt_sample.jpg",
               quality=88, optimize=True)

    base = "C:/Users/xiaol/Documents/code/android-tesseract-ocr/app/src/main/res/"
    for folder, px in (("mipmap-mdpi", 48), ("mipmap-hdpi", 72), ("mipmap-xhdpi", 96),
                       ("mipmap-xxhdpi", 144), ("mipmap-xxxhdpi", 192)):
        icon = make_icon(px)
        icon.save(base + folder + "/ic_launcher.png")
        round_icon = make_icon(px)
        round_icon.save(base + folder + "/ic_launcher_round.png")
    print("assets generated")
