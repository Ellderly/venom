"""Geometry of every custom model in the mod (units: Minecraft model pixels, Y down, front = -Z)."""
from .core import Model


def venom_model():
    """The full lethal-protector form. Uses the humanoid pivots so vanilla animation can drive it."""
    m = Model(128, 128, px=4)

    # ---------------- head ----------------
    head = m.part('head')
    # Keep the first cube as the only emissive eye shell; the renderer shares its baked geometry.
    head.box((-5, -9.8, -5), (10, 7, 10), mat='cranium')
    head.box((-4, -10.6, -3.8), (8, 2, 9), inflate=(0, -0.28, 0), mat='armor')
    head.box((-4.15, -3.55, -6.3), (8, 2, 10), mat='snout', faces={'bottom': 'mouth'})
    head.box((-3.25, -1.6, 0.25), (7, 3, 5), mat='snout', faces={'north': 'mouth'})
    for side in (-1, 1):
        brow = m.part('brow_left' if side < 0 else 'brow_right', 'head',
                      pivot=(side * 2.55, -8.85, -4.93), rot=(0.11, side * 0.09, -side * 0.29))
        brow.box((-2, -0.5, -0.55), (4, 1, 2), inflate=(0, -0.24, 0), mat='armor', uvkey='brow')
        cheek = m.part('cheek_left' if side < 0 else 'cheek_right', 'head',
                       pivot=(side * 4.47, -3.24, -1.65), rot=(0.21, -side * 0.09, side * 0.06))
        cheek.box((-0.7, -1.1, -2.7), (1, 2, 6), mat='snout', inflate=(0.07, 0, 0), uvkey='cheek')

    def tooth(part, x, y, z, height, up):
        oy = y - height if up else y
        part.box((x - 0.5, oy, z - 0.5), (1, height, 1), mat='tooth_up' if up else 'tooth',
                 inflate=(-0.16, 0, -0.18), uvkey='tooth_%s_%d' % ('u' if up else 'd', height))

    def fang(parent, x, y, z, length, up, index):
        # Two overlapping tapered steps keep a readable point in Minecraft's silhouette.
        # Sideways pitch and slight inward curl break up the former white picket fence.
        node = m.part('%s_fang_%d' % (parent.name, index), parent.name,
                      pivot=(x, y, z), rot=(0.18 if up else -0.23, 0, 0.19 if x > 0 else -0.19))
        direction = -1 if up else 1
        near = length - 1
        node.box((-0.5, min(0, direction*near), -0.5), (1, near, 1), mat='tooth_up' if up else 'tooth',
                 inflate=(0.04, 0, -0.05), uvkey='fang_base_%s_%d' % (up, near))
        node.box((-0.5, min(direction*near, direction*length)-0.12, -0.53), (1, 1, 1),
                 mat='fang_tip_up' if up else 'fang_tip', inflate=(-0.26, 0.14, -0.30), uvkey='fang_tip_%s' % up)

    # Fewer teeth, staggered in depth. Long canines are outside the lower row.
    for x, y, z, h in [(-2.0,-1.56,-6.05,2),(-0.85,-1.55,-6.12,1),
                       (0.43,-1.62,-6.13,2),(1.63,-1.51,-6.02,1)]:
        tooth(head, x, y, z, h, False)
    for i, side in enumerate((-1, 1)):
        fang(head, side*3.45, -1.84, -5.92, 4, False, i)
        for j, (z, h) in enumerate([(-4.9, 2),(-3.53, 2),(-2.08, 1)]):
            tooth(head, side*(4.02+0.18*j), -1.59-0.14*j, z, h, False)

    # ---------------- lower jaw (original animation hinge) ----------------
    jaw = m.part('jaw', 'head', pivot=(0, -1, 3.5))
    jaw.box((-4.15, 0.28, -9.3), (8, 2, 10), faces={'top': 'mouth'}, mat='snout')
    jaw.box((-3.48, 1.65, -8.65), (7, 2, 6), inflate=(0, -0.22, 0), mat='armor')
    jaw.box((-2.43, 1.32, -9.74), (5, 2, 3), inflate=(0, -0.12, 0), mat='snout')
    for i, (x, h) in enumerate([(-1.62,2),(-0.55,1),(0.55,2),(1.64,1)]):
        tooth(jaw, x, 0.62, -8.83 + .08*(i%2), h, True)
    for i, side in enumerate((-1, 1)):
        fang(jaw, side*2.77, .80, -8.66, 3, True, i)
        for j, (z, h) in enumerate([(-7.66, 2), (-6.28, 1), (-4.81, 2)]):
            tooth(jaw, side*(3.79-0.06*j), 0.74+0.07*j, z, h, True)

    # ---------------- tongue (segment chain, hidden until the jaw opens) ----------------
    t0 = m.part('tongue0', 'head', pivot=(0, -0.55, 1.0))
    t0.box((-1.5, -0.5, -3), (3, 1, 3), mat='tongue')
    t1 = m.part('tongue1', 'tongue0', pivot=(0, 0, -3))
    t1.box((-1.5, -0.5, -3), (3, 1, 3), mat='tongue', inflate=(-0.15, -0.04, 0))
    t2 = m.part('tongue2', 'tongue1', pivot=(0, 0, -3))
    t2.box((-1, -0.5, -3), (2, 1, 3), mat='tongue', inflate=(0.1, -0.06, 0))
    t3 = m.part('tongue3', 'tongue2', pivot=(0, 0, -3))
    t3.box((-1, -0.5, -3), (2, 1, 3), mat='tongue', inflate=(-0.15, -0.1, 0))
    t4 = m.part('tongue4', 'tongue3', pivot=(0, 0, -3))
    t4.box((-0.5, -0.5, -3), (1, 1, 3), mat='tongue_tip', inflate=(0.1, -0.15, 0))

    # ---------------- torso ----------------
    body = m.part('body')
    body.box((-7.5, -1.25, -4.1), (15, 6, 9), mat='muscle')            # upper rib cage
    body.box((-6.5, 4.1, -3.45), (13, 4, 7), mat='muscle')              # lower ribs
    body.box((-4.7, 7.7, -2.7), (10, 5, 6), inflate=(0.1, 0, 0.12), mat='muscle')
    body.box((-5, -3.0, -2.8), (10, 3, 8), mat='armor')                # high trapezius hump
    body.box((-2.4, -2.2, -4.14), (5, 8, 2), inflate=(0, 0, -0.25), mat='muscle')
    for side in (-1, 1):
        pec = m.part('pec_left' if side < 0 else 'pec_right', 'body',
                     pivot=(side*3.35, .5, -3.7), rot=(-0.07, side*0.12, -side*0.12))
        pec.box((-3, -1.5, -1.35), (6, 5, 2), inflate=(0, -0.22, 0), mat='muscle')

    # back tendrils (animated wisps)
    anchors = [(-4.2, 0.5), (4.2, 0.5), (-2.4, 3.6), (2.4, 3.6), (0, 1.6)]
    for i, (x, y) in enumerate(anchors):
        a = m.part('wisp%d_0' % i, 'body', pivot=(x, y, 4.6))
        a.box((-1, -1, 0), (2, 2, 4), inflate=-0.2, uvkey='wisp0')
        b = m.part('wisp%d_1' % i, 'wisp%d_0' % i, pivot=(0, 0, 3.6))
        b.box((-0.5, -0.5, 0), (1, 1, 4), inflate=0.2, uvkey='wisp1')
        c = m.part('wisp%d_2' % i, 'wisp%d_1' % i, pivot=(0, 0, 3.8))
        c.box((-0.5, -0.5, 0), (1, 1, 4), inflate=(-0.12, -0.12, 0), uvkey='wisp2')

    # ---------------- arms ----------------
    def arm(name, mirror):
        p = m.part(name, pivot=(5 if mirror else -5, 2, 0))

        def bx(o, s, **kw):
            if mirror:
                o = (-o[0] - s[0], o[1], o[2])
            p.box(o, s, mirror=mirror, **kw)

        sign = 1 if mirror else -1
        shoulder = m.part(name+'_shoulder', name, pivot=(sign*4.66, -1.1, .1),
                          rot=(-.10, sign*.11, sign*.23))
        shoulder.box((-4.5, -3.5, -4.05), (9, 7, 8), inflate=(0, -.09, 0),
                     mat='armor', uvkey='shoulder', mirror=mirror)
        bx((-7.8, 1.6, -3.15), (7, 5, 7), mat='muscle', uvkey='upperarm')
        extensor = m.part(name+'_extensor', name, pivot=(sign*4.96, 8.98, .35),
                          rot=(.065, sign*.085, -sign*.11))
        extensor.box((-3.5, -3, -3.75), (7, 6, 8), mat='muscle', uvkey='forearm', mirror=mirror)
        bx((-8.5, 11.15, -3.7), (7, 3, 7), mat='armor', uvkey='hand')
        # Offset the fingers as a continuous paw and keep the existing local arm pivot.
        for i, (x,z,depth) in enumerate([(-7.76,-2.98,2),(-6.15,-3.26,3),(-4.47,-3.1,4),(-2.95,-2.51,3)]):
            bx((x, 13.78-0.12*i, z), (1, depth, 2), mat='claw',
               inflate=(0.01 if i==0 else 0.06, 0, -.35), uvkey='finger_%d' % depth)
        bx((-1.76, 11.92, -2.03), (1, 3, 3), mat='claw', inflate=(0.06, 0, -0.16), uvkey='thumb')
        return p

    arm('right_arm', False)
    arm('left_arm', True)

    # ---------------- legs ----------------
    def leg(name, mirror):
        p = m.part(name, pivot=(1.9 if mirror else -1.9, 12, 0))

        def bx(o, s, **kw):
            if mirror:
                o = (-o[0] - s[0], o[1], o[2])
            p.box(o, s, mirror=mirror, **kw)

        bx((-4.12, -0.5, -3.2), (7, 7, 7), mat='muscle', uvkey='thigh')
        shin = m.part(name+'_shin', name, pivot=(.37 if mirror else -.37, 7.5, .24),
                      rot=(-.13, 0, .06 if mirror else -.06))
        shin.box((-3, -1.67, -3), (6, 5, 6), inflate=(.07,0,.06), mat='muscle', uvkey='shin', mirror=mirror)
        bx((-3.8, 9.95, -5.6), (7, 2, 9), mat='armor', uvkey='foot')
        for i, (x, z) in enumerate([(-3.52,-6.34),(-1.5,-7.09),(.7,-6.75)]):
            bx((x, 10.78, z), (2, 1, 2), mat='claw_fwd', inflate=(-0.22, -0.08, 0), uvkey='toe')
        return p

    leg('right_leg', False)
    leg('left_leg', True)

    m.pack()
    return m


def player_model():
    """Vanilla wide-arm player layout (64x64). Used to paint the suit / vein overlays in 3D."""
    m = Model(64, 64, px=4)

    def part(name, pivot, origin, size, uv):
        p = m.part(name, pivot=pivot)
        c = p.box(origin, size)
        c.uv = uv

    part('head', (0, 0, 0), (-4, -8, -4), (8, 8, 8), (0, 0))
    part('body', (0, 0, 0), (-4, 0, -2), (8, 12, 4), (16, 16))
    part('right_arm', (-5, 2, 0), (-3, -2, -2), (4, 12, 4), (40, 16))
    part('left_arm', (5, 2, 0), (-1, -2, -2), (4, 12, 4), (32, 48))
    part('right_leg', (-1.9, 12, 0), (-2, 0, -2), (4, 12, 4), (0, 16))
    part('left_leg', (1.9, 12, 0), (-2, 0, -2), (4, 12, 4), (16, 48))
    return m


def symbiote_model():
    """The wild symbiote: a crawling mass of living goo with reaching tendrils."""
    m = Model(64, 64, px=4)
    core = m.part('core', pivot=(0, 24, 0))
    core.box((-4, -5, -5), (8, 5, 10))
    core.box((-3, -6.4, -3.5), (6, 2, 7), inflate=(0, -0.2, 0))
    core.box((-5, -3, -3.5), (10, 3, 7), inflate=(0, -0.1, 0))
    head = m.part('head', 'core', pivot=(0, -4, -4.5))
    head.box((-2.5, -2.5, -4), (5, 4, 5), mat='symb_head')
    # crawling pseudopods
    spots = [(-4.5, -3.5, -1), (4.5, -3.5, 1), (-4.5, 3.5, -1), (4.5, 3.5, 1), (0, 5, 0)]
    for i, (x, z, s) in enumerate(spots):
        yaw = {0: 0.9, 1: -0.9, 2: 2.2, 3: -2.2, 4: 3.14159}[i]
        a = m.part('pod%d_0' % i, 'core', pivot=(x, -1.2, z), rot=(0, yaw, 0))
        a.box((-1, -1, -5), (2, 2, 5), uvkey='pod0')
        b = m.part('pod%d_1' % i, 'pod%d_0' % i, pivot=(0, 0, -5))
        b.box((-1, -1, -5), (2, 2, 5), inflate=-0.3, uvkey='pod1')
        c = m.part('pod%d_2' % i, 'pod%d_1' % i, pivot=(0, 0, -4.6))
        c.box((-0.5, -0.5, -4), (1, 1, 4), uvkey='pod2')
    # whipping feelers on the back
    for i, x in enumerate((-2, 2, 0)):
        a = m.part('feel%d_0' % i, 'core', pivot=(x, -5.5, 1 + (i == 2) * 2))
        a.box((-0.5, -5, -0.5), (1, 5, 1), inflate=0.15, uvkey='feel0')
        b = m.part('feel%d_1' % i, 'feel%d_0' % i, pivot=(0, -5, 0))
        b.box((-0.5, -5, -0.5), (1, 5, 1), inflate=-0.1, uvkey='feel1')
    m.pack()
    return m
