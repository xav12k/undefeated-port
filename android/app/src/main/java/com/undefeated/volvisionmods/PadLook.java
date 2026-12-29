package com.undefeated.volvisionmods;

/** How the touch buttons look: only colours and a kind of drawing, no picture files. */
final class PadLook {
    static final int PLASMA = 0, GLASS = 1, GLOW = 2, FLAT = 3, CLEAR = 4, PAD = 5, HERO = 6, COMIC = 7;

    final String name; final int kind;
    final int top, mid, low;      // the face, from above to below
    final int rim, press, icon;   // the edge, the face while it is held, the picture
    PadLook(String name, int kind, int top, int mid, int low, int rim, int press, int icon) {
        this.name = name; this.kind = kind; this.top = top; this.mid = mid; this.low = low;
        this.rim = rim; this.press = press; this.icon = icon;
    }
    static final PadLook[] ALL = {
        /* UNDEFEATED: comic-book hexagons, deep navy with a thick red edge and a dark red shadow, white line pictures (the first choice) */
        new PadLook("COMIC", COMIC, 0xC8121A40, 0xC8121A40, 0xC8121A40, 0xFFFF2B3C, 0xFFFF2B3C, 0xFFFFFFFF),
        /* UNDEFEATED: round ice-blue glass with a white edge and an electric glow, white line pictures of the hero's moves (the first choice) */
        new PadLook("HERO", HERO, 0x5EC2E8FF, 0x4686BCE8, 0x3E4A78AA, 0xFFFFFFFF, 0xFF9FE3FF, 0xFFFFFFFF),
        new PadLook("NEON", PLASMA, 0x78141A16, 0x780D1410, 0x78070B08, 0xFF62D61E, 0xFF8CFF2E, 0xFFF4FFEA),
        new PadLook("GLASS", GLASS, 0x96C8C8D2, 0x6E5A5A64, 0x6E323238, 0xFF41C41F, 0xFF7DFF3A, 0xFFE4E4E6),
        new PadLook("NEON", GLOW, 0x6E101424, 0x78080A16, 0x82040510, 0xFF35C9FF, 0xFFFFFFFF, 0xFFFFFFFF),
        new PadLook("FLAT", FLAT, 0x38000000, 0x38000000, 0x38000000, 0xFFFFFFFF, 0xFFFFFFFF, 0xFFFFFFFF),
        new PadLook("CLEAR", CLEAR, 0x70000000, 0x70000000, 0x70000000, 0xFFFFFFFF, 0xFFFFFFFF, 0xFFFFFFFF),
        new PadLook("GLASS PAD", PAD, 0x40FFFFFF, 0x30FFFFFF, 0x1EFFFFFF, 0x5AFFFFFF, 0xB0FFFFFF, 0xFFFFFFFF),        // a whole gamepad in glass: PadWhole, the first choice
    };
}
