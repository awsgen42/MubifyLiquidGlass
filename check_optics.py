"""CPU regression tests for the exact shader string in Optics.kt.
Requires numpy and skia-python 144.1. Padded crops, Gaussian filters and
layer composition use CPU Skia. Android's GPU and Compose are not run here.
"""
from pathlib import Path
import numpy as np
import skia

source = (Path(__file__).parent / "liquidglass/src/main/kotlin/Optics.kt").read_text().split('"""')[1]
effect = skia.RuntimeEffect.MakeForShader(source)

# Preserve the original full-strength optics in every historical case.
def optics_builder(refraction=1.):
    builder=skia.RuntimeShaderBuilder(effect)
    builder.setUniform('refraction',float(refraction))
    builder.setUniform('contour',[0.,0.])
    return builder

def check(w, h, r, density):
    pad = int(np.ceil(density * 11))
    width, height = w + 2*pad, h + 2*pad
    surface = skia.Surface(width, height)
    c = surface.getCanvas()
    def scene(offset, grid=True):
        c.clear(0xff172036)
        if grid:
            spacing = max(7,round(10*density))
            paint = skia.Paint(Color=0xff42bfff, StrokeWidth=spacing*.42)
            for x in range(offset, width, spacing):
                c.drawLine(x,0,x,height,paint)
            for y in range(offset, height, spacing):
                c.drawLine(0,y,width,y,paint)
        return surface.makeImageSnapshot()
    def render(src, power, night):
        b = optics_builder()
        b.setChild('scene', src.makeShader())
        b.setUniform('geom', [float(w),float(h),float(r),float(pad)])
        b.setUniform('look', [float(density),float(power),float(night)])
        b.setUniform('navigation',0.)
        b.setUniform('prism',[0.,0.])
        b.setUniform('optical', [-.6, -.8, 0., 1.])
        c.clear(0)
        c.drawPaint(skia.Paint(Shader=b.makeShader()))
        a = surface.makeImageSnapshot().toarray().astype(int)
        assert a[0,0,3]==0 and a[pad+h//2,pad+w//2,3]==255
        return a[pad:pad+h, pad:pad+w, :3]
    s = scene(0)
    off = render(s,0,0)
    day = render(s,1,0)
    night = render(s,1,1)
    mid = np.s_[h//3:2*h//3,w//3:2*w//3,:]
    # No magnification or specular in the flat central region.
    assert np.abs(day[mid]-off[mid]).max() <= 1
    assert np.count_nonzero(np.abs(day-off)>6)>w
    assert day[mid].mean() - night[mid].mean() > 85
    moved = render(scene(round(4*density)),1,0)
    assert np.abs(moved[mid]-day[mid]).mean()>12
    # Isolate displacement from tint and highlights. Same dark background,
    # one bright line inside the pane. At least one edge pixel must move.
    flat = scene(0,grid=False)
    ref = render(flat,1,0)
    c.clear(0xff172036)
    x = w//2
    y = pad + round(8*density)
    c.drawLine(0,y,width,y,skia.Paint(Color=0xffffffff,StrokeWidth=2*density))
    stripe = render(surface.makeImageSnapshot(),1,0)
    depth = int(3*density)
    assert np.max(np.abs(stripe[:depth,x]-ref[:depth,x])) > 14
    print(f'PASS  {w}x{h}  {density}x  r={r}')

for case in [(320,64,30,1), (656,128,64,2), (954,186,84,3), (288,136,24,1),
             (432,96,48,1.5), (192,192,96,3), (320,60,0,1)]:
    check(*case)

# Morph path, tilt response and zoom use the production optical uniforms.
def check_live(w, h, r):
    pad = 12
    sw, sh = w + 2*pad, h + 2*pad
    surface = skia.Surface(sw, sh)
    c = surface.getCanvas()
    c.clear(0xff26334c)
    base = surface.makeImageSnapshot()
    def paint(source, lx, zoom, tint):
        b = optics_builder()
        b.setChild('scene', source.makeShader())
        b.setUniform('geom', list(map(float, [w,h,r,pad])))
        b.setUniform('look', [2.,1.,0.])
        b.setUniform('navigation',0.)
        b.setUniform('prism',[0.,0.])
        b.setUniform('optical', [lx,-.6,zoom,tint])
        c.clear(0)
        c.drawPaint(skia.Paint(Shader=b.makeShader()))
        return surface.makeImageSnapshot().toarray().astype(int)[pad:pad+h,pad:pad+w,:]
    left = paint(base,-.8,.27,.24)
    right = paint(base,.8,.27,.24)
    # Swapping the light direction mirrors the highlights, not the geometry.
    assert np.allclose(left[:,::-1],right,atol=2)
    assert np.count_nonzero(np.abs(left-right)>9) > h
    assert np.array_equal(left[:,:,3], right[:,:,3])
    assert left[0,0,3] == 0 and left[h//2,w//2,3] == 255
    assert (paint(base,-.8,.27,1.)[h//2,w//2,:3].mean() -
            left[h//2,w//2,:3].mean()) > 50
    # A vertical stripe moves away from the centre under magnification.
    c.clear(0xff26334c)
    x = pad+w//2+26
    c.drawLine(x,0,x,sh,skia.Paint(Color=0xffffffff,StrokeWidth=6))
    stripe = surface.makeImageSnapshot()
    def centre(zoom):
        line = paint(stripe,-.8,zoom,0.)[h//2, w//2:w//2+64, :3].mean(axis=1)
        return np.flatnonzero(line>205).mean()
    assert 8 < centre(.27) - centre(0.) < 12
    print(f'PASS  directional lighting, magnification and tint   {w}x{h} r={r}')
for case in [(272,272,136), (358,230,115), (444,188,94), (356,228,78), (268,268,62)]:
    check_live(*case)

# A deterministic swatch test. Measures the flat centre behind control text
# without the Android compositor, screen color management or transient flashes.
def test_label_contrast():
    from itertools import product
    palette = list(product(range(0,256,51), repeat=3))
    w, h, pad = 296, 84, 4
    s = skia.Surface(w+pad*2,h+pad*2)
    c = s.getCanvas()
    c.clear(0xff172036)
    for i,(r,g,b) in enumerate(palette):
        x = i+pad+40
        c.drawRect(skia.Rect.MakeXYWH(x,0,1,h+2*pad),skia.Paint(Color=skia.Color(r,g,b)))
    image = s.makeImageSnapshot()
    def lum(rgb):
        x = np.asarray(rgb,dtype=float)/255
        y = np.where(x<=.04045,x/12.92,((x+.055)/1.055)**2.4)
        return y @ np.array([.2126,.7152,.0722])
    for night in (0.,1.):
        for tint in (0.,.56,1.):
            builder = optics_builder()
            builder.setChild('scene',image.makeShader())
            builder.setUniform('geom', [float(w),float(h),32.,float(pad)])
            builder.setUniform('look', [1.,1.,night])
            builder.setUniform('navigation',0.)
            builder.setUniform('prism',[0.,0.])
            builder.setUniform('optical', [-.6,-.8,0.,tint])
            c.drawPaint(skia.Paint(Shader=builder.makeShader()))
            rgb=s.makeImageSnapshot().toarray(colorType=skia.ColorType.kRGBA_8888_ColorType)[pad+h//2,pad+40:pad+256,:3]
            fg=lum([255,255,255] if night else [12,25,47])
            bg=lum(rgb)
            ratio=(np.maximum(bg,fg)+.05)/(np.minimum(bg,fg)+.05)
            assert len(ratio)==216 and np.min(ratio)>=4.5, (night,tint,np.min(ratio))
            print('PASS  label contrast ·', 'dark' if night else 'light', f'tint {tint:.2f} · 216 colors · minimum {np.min(ratio):.2f}:1')
test_label_contrast()

def test_clear_edge():
    w,h,p=180,90,4
    s=skia.Surface(w+p*2,h+p*2)
    c=s.getCanvas()
    c.clear(0xff000000)
    for i in range(10):
        x=p+36+i*10
        c.drawRect(skia.Rect.MakeXYWH(x,0,5,h+2*p), skia.Paint(Color=0xffffffff))
    image=s.makeImageSnapshot()
    b=optics_builder()
    b.setChild('scene', image.makeShader())
    b.setUniform('geom',[float(w),float(h),32.,float(p)])
    b.setUniform('look',[1.,1.,0.])
    b.setUniform('navigation',0.)
    b.setUniform('prism',[0.,0.])
    b.setUniform('optical',[-.6,-.8,.27,0.])
    c.drawPaint(skia.Paint(Shader=b.makeShader()))
    result=s.makeImageSnapshot().toarray().astype(int)
    # The only input colors here are black and white. No chromatic fringing
    # should appear even at refracted edges. The central stripes remain crisp.
    assert np.ptp(result[:,:,:3],axis=2).max() <= 1
    assert np.ptp(result[p+h//2,45:130,0])>=250
    print('PASS  resting optics · no RGB splitting on black/white bars')
test_clear_edge()

# Compare the production shader at the same location with only motion changed.
# The mask follows the signed distance used by the rounded glass geometry.
def test_prism(w, h, r, density):
    pad = 10
    s = skia.Surface(w+pad*2,h+pad*2)
    c = s.getCanvas()
    c.clear(0xff1f1f1f)
    for x in range(0, w+pad*2, 8):
        c.drawRect(skia.Rect.MakeXYWH(x,0,4,h+pad*2),skia.Paint(Color=0xffececec))
    source = s.makeImageSnapshot()
    def draw(velocity, zoom=.27, refraction=1.):
        b = optics_builder(refraction)
        b.setChild('scene', source.makeShader())
        b.setUniform('geom', list(map(float,[w,h,r,pad])))
        b.setUniform('look',[float(density),1.,0.])
        b.setUniform('optical',[-.6,-.8,zoom,0.])
        b.setUniform('navigation',0.)
        b.setUniform('prism', list(map(float,velocity)))
        c.clear(0)
        c.drawPaint(skia.Paint(Shader=b.makeShader()))
        return s.makeImageSnapshot().toarray(colorType=skia.ColorType.kRGBA_8888_ColorType).astype(int)[pad:-pad,pad:-pad]
    static=draw((0,0))
    dx=draw((.92,0))
    opposite=draw((-.92,0))
    vertical=draw((0,.92))
    y,x=np.mgrid[:h,:w]
    a,b=np.abs(x+.5-w/2)-w/2+r,np.abs(y+.5-h/2)-h/2+r
    depth=r-np.hypot(np.maximum(a,0),np.maximum(b,0))-np.minimum(np.maximum(a,b),0)
    edge=(depth>=0) & (depth<12*density)
    assert np.count_nonzero(edge)>0
    for frame in (dx, opposite, vertical):
        change=np.max(abs(frame-static),axis=2)
        assert np.array_equal(frame[:,:,3],static[:,:,3])
        assert change[depth>=12*density].max()==0
        assert np.count_nonzero(change[edge]>20) > np.count_nonzero(edge)*.09
        # Test in the region beyond the narrow highlight. Black/white bars
        # only acquire color here if the red and blue samples actually diverge.
        stripe=(depth>=6*density)&(depth<9*density)
        assert np.ptp(frame[stripe,:3],axis=1).max()>100
    assert np.max(abs(dx-opposite))>70 and np.max(abs(dx-vertical))>70
    assert np.array_equal(draw((0,0)),static)
    # Turning off refraction removes the moving magnifier's chromatic rim.
    # Neither the zoom nor its center sample may track the slider.
    off=draw((.92,0),refraction=0.)
    assert np.array_equal(off,draw((0.,0.),refraction=0.))
    middle=depth>=15*density
    assert np.any(middle) and np.array_equal(off[middle],static[middle])
    assert np.array_equal(draw((.92,0),refraction=.5)[middle],static[middle])
    # No prism shift on a standard pane under text, even with non-zero input.
    assert np.array_equal(draw((1,0),0.),draw((0,0),0.))
    print(f'PASS  moving RGB rays, neutral center, both axes, reversal and rest · {w}x{h}')
for geometry in [(136,136,68,1),(444,188,94,2),(402,402,93,3)]:
    test_prism(*geometry)

# Exercise both independently sampled navigation surfaces on moving detail.
def test_nav(night, indicator):
    w,h,pad= (228,112,16) if indicator else (732,132,16)
    view=skia.Surface(w+2*pad,h+2*pad)
    c=view.getCanvas()
    def paint(phase, velocity=0.):
        c.clear(0xff223f78)
        for i in range(-1,30):
            x=phase+36*i
            c.drawRect(skia.Rect.MakeXYWH(x,0,18,h+2*pad),skia.Paint(Color=0xffa2fcd6))
        b=optics_builder()
        b.setChild('scene',view.makeImageSnapshot().makeShader())
        b.setUniform('navigation',2. if indicator else 1.)
        b.setUniform('geom',list(map(float,[w,h,h/2,pad])))
        b.setUniform('look',[2.,.75 if indicator else .78,float(night)])
        b.setUniform('optical',[-.60,-.80,0.,0.])
        b.setUniform('prism',[float(velocity),0.])
        c.clear(0)
        c.drawPaint(skia.Paint(Shader=b.makeShader()))
        return view.makeImageSnapshot().toarray(colorType=skia.ColorType.kRGBA_8888_ColorType).astype(int)[pad:-pad,pad:-pad]
    still=paint(0)
    shifted=paint(18)
    energized=paint(0,.85)
    center=np.s_[h//2-9:h//2+9,w//2-45:w//2+45,:3]
    assert np.mean(abs(still[center]-shifted[center]))>18
    # The optical axis stays clear while the shoulders now sample RGB rays.
    axis=np.s_[h//2-9:h//2+9,w//2-10:w//2+10,:3]
    assert np.array_equal(still[axis],energized[axis])
    assert still[0,0,3]==0 and still[h//2,w//2,3]==255
    if indicator:
        assert np.count_nonzero(abs(energized-still)>10)>w*2
        assert np.array_equal(energized[:,:,3],still[:,:,3])
    else:
        assert np.array_equal(still,energized)
    print('PASS  moving backdrop through', 'thumb' if indicator else 'track', 'night' if night else 'day')
for night in (False,True):
    for indicator in (False,True):
        test_nav(night,indicator)


def test_neutral_control(night, zoom):
    w,h,pad=292,112,16
    s=skia.Surface(w+2*pad,h+2*pad)
    c=s.getCanvas()
    for x in range(w+2*pad):
        code=int(255*x/(w+2*pad-1))
        c.drawRect(skia.Rect.MakeXYWH(x,0,1,h+2*pad),skia.Paint(Color=skia.Color(code,code,code)))
    src=s.makeImageSnapshot()
    for tint in [0.,.56,1.]:
        b=optics_builder()
        b.setChild('scene',src.makeShader())
        b.setUniform('navigation',2. if zoom else 1.)
        b.setUniform('geom',[float(w),float(h),float(h/2),float(pad)])
        b.setUniform('look',[2.,.94,float(night)])
        b.setUniform('optical',[-.6,-.8,zoom,tint])
        b.setUniform('prism',[0. if zoom else 1.,0.])
        c.clear(0)
        c.drawPaint(skia.Paint(Shader=b.makeShader()))
        rgb=s.makeImageSnapshot().toarray()[:,:,:3].astype(int)
        assert np.ptp(rgb,axis=2).max()<=1
    print('PASS  neutral gradient ·', 'thumb' if zoom else 'tray', 'dark' if night else 'light')
for night in [False,True]:
    for zoom in [0.,.055]:
        test_neutral_control(night,zoom)

def check_definition(night, control):
    w, h, pad = 300, 128, 16
    surface = skia.Surface(w+2*pad,h+2*pad)
    c = surface.getCanvas()
    c.clear(0xff434343)
    c.drawRect(skia.Rect.MakeXYWH(pad + w/2,0,w/2+pad,h+2*pad),skia.Paint(Color=0xffbbbbbb))
    src = surface.makeImageSnapshot()
    def render(gain):
        b = optics_builder()
        b.setChild('scene',src.makeShader())
        b.setUniform('navigation',float(control))
        b.setUniform('geom',[float(w),float(h),float(h/2),float(pad)])
        b.setUniform('look',[2.,.94,float(night)])
        b.setUniform('optical',[-.6,-.8,.27,.112])
        b.setUniform('prism',[0.,0.])
        b.setUniform('definition',float(gain))
        c.clear(0)
        c.drawPaint(skia.Paint(Shader=b.makeShader()))
        return surface.makeImageSnapshot().toarray().astype(int)[pad:-pad,pad:-pad]
    frames=[render(((x - .45) / .55)**2) for x in (.45, .80, .90, 1.)]
    if control:
        assert all(np.array_equal(frames[0],f) for f in frames[1:])
    else:
        levels=[]
        for f in frames:
            a,b=f[64,120,:3],f[64,180,:3]
            assert np.ptp(a)<=2 and np.ptp(b)<=2 and 0<a.min()<b.max()<255
            assert np.array_equal(f[:,:,3],frames[0][:,:,3])
            levels.append((b-a).mean())
        assert all(a+1<b for a,b in zip(levels,levels[1:])),levels
    print('PASS  high clarity ·', 'controls protected' if control else 'increasing lens detail', 'dark' if night else 'light')
for night in (False, True):
    for control in (False, True):
        check_definition(night,control)

# Keep the 0.7 and 0.8 material presets as a regression baseline.
# Approximate the diffusion kernel on a known 16dp pattern at 2x. Compare
# contrast in the central 100dp using the actual AGSL source, the panel tint
# and a mid-panel wash. This excludes text, shadows and device color management.
def check_menu_detail(dark, tint):
    w,h,pad=540,434,42
    surface=skia.Surface(w+2*pad,h+2*pad)
    canvas=surface.getCanvas()
    canvas.clear(0xff303030)
    for x in range(0,w+2*pad,32):
        canvas.drawRect(skia.Rect.MakeXYWH(x,0,16,h+2*pad),skia.Paint(Color=0xffd9d9d9))
    scene=surface.makeImageSnapshot()
    def detail(clarity, factor, wash, tone):
        soft=1.-clarity
        sig=2*(.82+7.18*soft*(.58+.42*soft))
        canvas.clear(0)
        p=skia.Paint(ImageFilter=skia.ImageFilters.Blur(sig,sig,skia.TileMode.kClamp))
        canvas.drawImage(scene,0,0,skia.SamplingOptions(),p)
        b=optics_builder()
        b.setChild('scene',surface.makeImageSnapshot().makeShader())
        b.setUniform('geom',[float(w),float(h),50.,float(pad)])
        b.setUniform('look',[2.,.86,float(dark)])
        b.setUniform('optical',[-.6,-.8,0.,factor*tint])
        b.setUniform('navigation',1.)
        b.setUniform('liquid',[1.,0.])
        b.setUniform('prism',[0.,0.])
        b.setUniform('definition',0.)
        canvas.clear(0)
        canvas.drawPaint(skia.Paint(Shader=b.makeShader()))
        samples=surface.makeImageSnapshot().toarray()[pad+h//2,pad+170:pad+370,1].astype(float)
        gray=samples*(1.-wash)+tone*wash
        assert gray.min()>138 if not dark else gray.max()<102
        return np.std(gray)
    prev=detail(.32,1.,(0x44 if dark else 0x4A)/255,(27 if dark else 255))
    now=detail(.52+.37*.90,.66,(0x2C if dark else 0x31)/255,(16 if dark else 255))
    assert now>prev+6 and now>8, (prev,now)
    print(f"PASS  menu detail · {'dark' if dark else 'light'} · tint {tint} · standard deviation {prev:.1f} to {now:.1f}")
for night in (False,True):
    for tint in (0.,.56,1.):
        check_menu_detail(night,tint)

# Exercise the 0.11 menu and navigation uniforms at the same scale, using
# alternating warm and cool samples so that a flat wash cannot pass.
def check_liquid(night, menu):
    w,h,pad=360,160,32
    surface=skia.Surface(w+2*pad,h+2*pad)
    c=surface.getCanvas()
    c.clear(0xff2564aa)
    for x in range(0,w+2*pad,48):
        c.drawRect(skia.Rect.MakeXYWH(x,0,24,h+2*pad),skia.Paint(Color=0xffdb824d))
    texture=surface.makeImageSnapshot()
    c.clear(0xff474747)
    neutral=surface.makeImageSnapshot()

    def draw(direction, bevel, src=texture):
        b=optics_builder()
        b.setChild('scene',src.makeShader())
        b.setUniform('geom',[float(w),float(h),50. if menu else 80.,float(pad)])
        b.setUniform('navigation',1. if menu else 2.)
        b.setUniform('liquid',[float(bevel),float(direction)])
        b.setUniform('prism',[0.,0.])
        b.setUniform('definition',0.)
        b.setUniform('look',[2.,.95 if menu else .75,float(night)])
        b.setUniform('optical',[-.60,-.80,.032 if menu else 0.,.56*.56 if menu else 0.])
        c.clear(0)
        c.drawPaint(skia.Paint(Shader=b.makeShader()))
        frame=surface.makeImageSnapshot().toarray(colorType=skia.ColorType.kRGBA_8888_ColorType)
        return frame[pad:-pad,pad:-pad].astype(int)
    base=draw(0,False)
    if menu:
        glass=draw(0,True)
        center=glass[40:-40,50:-50,:3]
        hue=center[:,:,0]-center[:,:,2]
        assert hue.min() < -25 and hue.max() > 25
        assert center.max()<98 if night else (center @ [.213,.715,.072]).min()>140
        assert np.count_nonzero(abs(glass[:18]-base[:18])>6)>400
        other=glass
    else:
        left,right=draw(-1,False),draw(1,False)
        for side in (left,right):
            assert np.array_equal(base[40:-40,45:-45],side[40:-40,45:-45])
            assert np.array_equal(base[:,:,3],side[:,:,3])
        assert np.count_nonzero(abs(left-right)>4)>350
        # Isolate glint direction from the displaced position of a color boundary.
        l_glint,r_glint=draw(-1,False,neutral),draw(1,False,neutral)
        assert l_glint[68:92,2:6,:3].mean()>r_glint[68:92,2:6,:3].mean()+4
        assert r_glint[68:92,-6:-2,:3].mean()>l_glint[68:92,-6:-2,:3].mean()+4
        other=right
    assert np.array_equal(base[:,:,3],other[:,:,3])
    assert other[0,0,3]==0 and other[h//2,w//2,3]==255
    print('PASS  liquid ·', 'menu bevel and contrast' if menu else 'directional nav rim', 'dark' if night else 'light')
for night in (False,True):
    for menu in (False,True):
        check_liquid(night,menu)

# Backdrop colors pass unchanged through the resting and moving center.
# Pass nonzero tint too, so the clear branch cannot inherit a global scrim.
def raised_tab(night, tint):
    w,h,pad = 306,160,24
    surface=skia.Surface(w+2*pad,h+2*pad)
    canvas=surface.getCanvas()
    for color in [0xff000000,0xff777777,0xffffffff,0xff206cc3,0xffca6343]:
        canvas.clear(color)
        image=surface.makeImageSnapshot()
        b=optics_builder()
        b.setChild('scene',image.makeShader())
        b.setUniform('geom',[float(w),float(h),2000.,float(pad)])
        b.setUniform('look',[2.,.75,float(night)])
        b.setUniform('navigation',2.)
        b.setUniform('optical',[-.6,-.8,0.,float(tint)])
        b.setUniform('prism',[0.,0.])
        b.setUniform('definition',0.)
        b.setUniform('liquid',[0.,-.75])
        canvas.clear(0)
        canvas.drawPaint(skia.Paint(Shader=b.makeShader()))
        rgba=surface.makeImageSnapshot().toarray()
        assert np.array_equal(rgba[pad+40:-pad-40,pad+48:-pad-48],image.toarray()[pad+40:-pad-40,pad+48:-pad-48])
    print('PASS  raised tab · five swatches unchanged ·', 'dark' if night else 'light', 'tint', tint)
for night in [False,True]:
    for tint in [0.,.56,1.]:
        raised_tab(night,tint)

def capsule_depth(w,h):
    # Distance in physical pixels, evaluated at the same pixel centers as Skia.
    y,x=np.ogrid[:h,:w]
    r=min(w,h)/2
    a,b=np.abs(x+.5-w/2)-w/2+r,np.abs(y+.5-h/2)-h/2+r
    return r-np.hypot(np.maximum(a,0),np.maximum(b,0))-np.minimum(np.maximum(a,b),0)

# Render the Lab's one-dp white lines on a blue-violet surface. A second
# pass omits the grid to distinguish real optical displacement from shine.
def clear_grid(density, night, header=False):
    cases=[
        (1,285,66),   # full track
        (2,91,56),    # one slot
        (2,118,80),   # extended tab
        (3,84,44),    # text action
        (3,63,63),    # search
        (3,67,54),    # pressed cap
    ]
    if header:
        # All three header sizes use the stationary gallery button profile.
        # The Lab varies the plate independently of the row and its text.
        cases=[(3,204,48),(3,262,56),(3,318,65)]
    for kind,wdp,hdp in cases:
        w,h,pad=[round(x*density) for x in (wdp,hdp,12)]
        W,H=w+2*pad,h+2*pad
        s=skia.Surface(W,H)
        c=s.getCanvas()
        shade=skia.GradientShader.MakeLinear([(0,0),(W,H)],[0xff1ecaed,0xff175ee0,0xff5b36ce])
        c.drawPaint(skia.Paint(Shader=shade))
        plain=s.makeImageSnapshot()
        step=round(16*density)
        offset=.5 if round(density)%2 else 0.
        line=skia.Paint(Color=0xffffffff,StrokeWidth=density,AntiAlias=True)
        for x in range(pad+round(4*density),W,step):
            c.drawLine(x+offset,0,x+offset,H,line)
        for y in range(pad+round(5*density),H,step):
            c.drawLine(0,y+offset,W,y+offset,line)
        grid=s.makeImageSnapshot()
        def pixels(image):
            return image.toarray(colorType=skia.ColorType.kRGBA_8888_ColorType,
                alphaType=skia.AlphaType.kPremul_AlphaType)[pad:-pad,pad:-pad].astype(np.int16)
        def paint(image,velocity,refraction=1.):
            b=optics_builder(refraction)
            b.setChild('scene',image.makeShader(samplingOptions=skia.SamplingOptions(skia.FilterMode.kLinear)))
            radius=36. if header else 1000.
            strength=1. if header else {1:.78,2:.75,3:.9}[kind]
            b.setUniform('geom',[float(w),float(h),radius*density,float(pad)])
            b.setUniform('look',[float(density),strength,float(night)])
            b.setUniform('optical',[-.6,-.8,0.,0.])
            b.setUniform('navigation',float(kind))
            b.setUniform('liquid',[0.,velocity])
            b.setUniform('prism',[velocity*.78,0.])
            b.setUniform('definition',0.)
            c.clear(0)
            c.drawPaint(skia.Paint(Shader=b.makeShader()))
            return pixels(s.makeImageSnapshot())

        depth=capsule_depth(w,h)
        center=depth>=9*density
        outside=depth < -1.
        rim=(depth>0)&~center
        original=pixels(grid)
        assert center.any() and outside.any()
        assert np.count_nonzero(original[center,0]>245)>10
        assert np.count_nonzero(original[center,0]<128)>100
        still=paint(grid,0.)
        if header:
            # Subtract the flat, lit bevel. Refraction must move detail on
            # all four sides, including the rounded ends of a wide plate.
            flat=paint(grid,0.,0.)
            assert np.array_equal(flat[center],original[center])
            assert np.array_equal(paint(grid,0.,.5)[center],original[center])
            y,x=np.ogrid[:h,:w]
            delta=np.max(np.abs(still-flat),axis=2)
            for side in (x<9*density,x>=w-9*density,y<9*density,y>=h-9*density):
                assert np.count_nonzero(side&rim&(delta>8))>2,(density,wdp,night)
        for v in (0.,1.,-1.):
            frame=still if v==0 else paint(grid,v)
            assert np.array_equal(frame[center],original[center]),(density,kind,wdp,night,v)
            assert np.all(frame[outside]==0) and np.array_equal(frame[:,:,3],still[:,:,3])
            if kind==2 and v:
                assert np.abs(frame[rim]-still[rim]).max()>12
            elif kind!=2:
                # Search and the tray cannot borrow velocity from the selection.
                assert np.array_equal(frame,still)
        if density==2.:
            # Even a zero or partial source alpha must survive the center sample.
            c.clear(0)
            c.drawRect(skia.Rect.MakeXYWH(0,0,W/2,H),skia.Paint(Color=0x886633cc))
            partial=s.makeImageSnapshot()
            assert np.array_equal(paint(partial,1.)[center],pixels(partial)[center])
        # A curved edge should bring a nearby white line into an area
        # that had only the unmarked blue background at source.
        no_line=np.all(original==pixels(plain),axis=2)
        moved=np.max(np.abs(still-paint(plain,0.)),axis=2)
        assert np.count_nonzero((moved>20)&rim&no_line)>5,(density,kind,wdp)
    label='header · three sizes · four edges' if header else 'six control shapes'
    print('PASS  16 dp grid · exact center and refracting rim ·',label,
          density,'px/dp ·','dark' if night else 'light')
for density in (1.,2.,2.625,3.):
    for night in (False,True):
        clear_grid(density,night)
        clear_grid(density,night,header=True)

# Sharp H stems isolate dispersion at the curved ends. No blur prepass.
def check_nav_rays(night):
    w,h,pad = 308,160,24
    surface = skia.Surface(w+2*pad,h+2*pad)
    c = surface.getCanvas()
    mode = 'dark' if night else 'light'
    c.clear(0xff202020 if night else 0xfffafafa)
    blank = surface.makeImageSnapshot()
    ink = skia.Paint(Color=0xfffafafa if night else 0xff202020)
    for x in range(-6,w+2*pad,44):
        for y in (pad+33,pad+89):
            for dx in (0,19):
                c.drawRect(skia.Rect.MakeXYWH(x+dx,y,7,38),ink)
            c.drawRect(skia.Rect.MakeXYWH(x,y+15,26,6),ink)
    text = surface.makeImageSnapshot()
    original=text.toarray(colorType=skia.ColorType.kRGBA_8888_ColorType)[pad:-pad,pad:-pad]
    depth=capsule_depth(w,h)
    center=depth>=18.     # 9 dp at 2 px/dp
    y,x=np.ogrid[:h,:w]
    curved=(depth>=1.) & (depth<18.) & (y>=33) & (y<127)
    sides=[curved & (x<h//2),curved & (x>=w-h//2)]

    def draw(split, flow, src=text, tray=False, refraction=1.):
        builder = optics_builder(refraction)
        builder.setChild('scene',src.makeShader(
            samplingOptions=skia.SamplingOptions(skia.FilterMode.kLinear)))
        builder.setUniform('geom',[float(w),float(h),2000.,float(pad)])
        builder.setUniform('navigation',1. if tray else 2.)
        builder.setUniform('look',[2.,.78 if tray else .75,float(night)])
        builder.setUniform('optical',[-.60,-.80,0.,0.])
        builder.setUniform('prism',[float(split),0.])
        builder.setUniform('liquid',[0.,float(flow)])
        builder.setUniform('definition',0.)
        c.clear(0)
        c.drawPaint(skia.Paint(Shader=builder.makeShader()))
        rgba=surface.makeImageSnapshot().toarray(colorType=skia.ColorType.kRGBA_8888_ColorType)
        return rgba[pad:-pad,pad:-pad].astype(np.int16)

    def chroma(frame):
        return np.ptp(frame[:,:,:3],axis=2)

    stopped,disabled = draw(0,0),draw(0,1)
    assert chroma(stopped).max() <= 1 and chroma(disabled).max() <= 1
    assert np.count_nonzero(abs(disabled-stopped)>3)>50
    assert np.array_equal(stopped,draw(0,0))
    print('PASS  stopped and disabled nav retain neutral stems ·', mode)

    for direction in (-1,1):
        assert chroma(draw(direction*.78,direction,blank)).max()<=1
        tray=draw(direction*.78,direction,tray=True)
        assert np.array_equal(tray,draw(0,direction,tray=True))
        assert chroma(tray).max()<=1
    print('PASS  flat fill and tray remain neutral in both directions ·', mode)

    right,left=draw(.78,1),draw(-.78,-1)
    for a in (right,left):
        assert np.array_equal(a[:,:,3],stopped[:,:,3])
        assert np.array_equal(a[center],original[center])
        for side in sides:
            assert np.mean(chroma(a)[side]>18)>.25
    print('PASS  sharp backdrop letters split only along both curved ends ·',mode)

    # A linear grayscale ramp along the inward normal separates optical
    # displacement from changes in brightness due to the white bevel.
    ramp=np.empty((h+2*pad,w+2*pad,4),dtype=np.uint8)
    ramp[:,:,:3]=np.pad(np.clip(12*depth,0,255),pad)[:,:,None]
    ramp[:,:,3]=255
    swatch=skia.Image.fromarray(ramp,colorType=skia.ColorType.kRGBA_8888_ColorType)
    off=draw(.78,1,refraction=0.)
    assert np.array_equal(off,draw(0.,1,refraction=0.))
    assert chroma(off).max()<=1 and np.array_equal(off[center],original[center])
    flat=draw(.78,1,blank,refraction=0.)
    for tray in (False,True):
        displacement=[]
        zero=draw(0.,1,swatch,tray,0.)
        for amount in (0.,.25,.50,.75,1.):
            sample=draw(0.,1,swatch,tray,amount)
            assert np.array_equal(sample[center],zero[center])
            assert np.array_equal(sample[:,:,3],zero[:,:,3])
            displacement.append([float((sample-zero)[side,0].mean()) for side in sides])
        assert np.min(np.diff(displacement,axis=0))>.5,displacement
    for amount in (0.,.25,.50,.75,1.):
        assert np.array_equal(draw(.78,1,blank,refraction=amount),flat)
        assert np.array_equal(draw(.78,1,refraction=amount)[center],original[center])
    print('PASS  refraction · zero split, increasing edge displacement, unchanged light and center ·',mode)

    # Hold flow fixed while reversing Prism to isolate the wavelength order.
    # Then reverse both together to exercise the real swipe path.
    reversed_prism=draw(-.78,1)
    for side in sides:
        r=(right[:,:,0]-right[:,:,2])[side].astype(float)
        l=(left[:,:,0]-left[:,:,2])[side].astype(float)
        flip=(reversed_prism[:,:,0]-reversed_prism[:,:,2])[side].astype(float)
        assert np.mean((np.abs(r)>10)&(np.abs(l)>10)&(r*l<0))>.20
        shared=(np.abs(r)>6)&(np.abs(flip)>6)
        assert shared.mean()>.25 and np.all((r*flip)[shared]<0)
    print('PASS  swipe reversal swaps red and blue fringes on letter stems ·',mode)

    # The optical axis stays fixed. On the moving shoulders the mean fringe
    # amplitude rises in small steps from zero, including low slider values.
    levels=[]
    for gain in (0.,.04,.08,.12,.16,.2,.24,.28,.32,.50,.78):
        frame=draw(gain,1)
        assert np.array_equal(frame[center],original[center])
        levels.append(np.mean([chroma(frame)[side].mean() for side in sides]))
    assert levels[0]<=1 and levels[1]<2 and levels[-1]>2*levels[5], levels
    assert all(0<=b-a<=.24*levels[-1] for a,b in zip(levels[:8],levels[1:9])), levels
    print('PASS  fixed center and gradual Prism fade ·',mode,'· 20%/78% chroma',
          round(levels[5],1),round(levels[-1],1))

for night in (False,True):
    check_nav_rays(night)

# Transparent foreground is rendered separately from the clear background.
# The ring and H are vector outlines, independent of the host's installed fonts.
ink_source = (Path(__file__).parent / 'liquidglass/src/main/kotlin/NavInk.kt').read_text()
ink_effect = skia.RuntimeEffect.MakeForShader(ink_source.split('INK_OPTICS = """',1)[1].split('"""',1)[0])

def check_nav_ink(night):
    mode = 'dark' if night else 'light'
    w,h = 560,112
    surface = skia.Surface(w,h)
    c = surface.getCanvas()
    c.clear(0)
    blank = surface.makeImageSnapshot()
    value = 0xfffafafa if night else 0xff151515
    ring = skia.Paint(Color=value,Style=skia.Paint.kStroke_Style,StrokeWidth=4.,AntiAlias=True)
    stem = skia.Paint(Color=value,AntiAlias=True)
    for x in (76,184,280,376,484):
        c.drawCircle(x,42,19.5,ring)
        for dx in (-12,7):
            c.drawRect(skia.Rect.MakeXYWH(x+dx,73,5,24),stem)
        c.drawRect(skia.Rect.MakeXYWH(x-7,83,14,4),stem)
    source = surface.makeImageSnapshot()

    def pixels(image):
        return image.toarray(colorType=skia.ColorType.kRGBA_8888_ColorType,
            alphaType=skia.AlphaType.kPremul_AlphaType).astype(np.int16)

    def draw(lift,split,rims=(76.,76.),image=source):
        b=skia.RuntimeShaderBuilder(ink_effect)
        b.setChild('ink',image.makeShader(
            samplingOptions=skia.SamplingOptions(skia.FilterMode.kLinear)))
        b.setUniform('capsule',[280.,56.,132.,76.])
        b.setUniform('optical',[2.,float(lift),float(split),float(night)])
        b.setUniform('rim',list(rims))
        c.clear(0)
        c.drawPaint(skia.Paint(Shader=b.makeShader()))
        return pixels(surface.makeImageSnapshot())

    original = pixels(source)
    assert np.array_equal(original,draw(0,0))
    assert not draw(1,.78,image=blank).any()
    print('PASS  foreground · transparent input and unchanged rest ·',mode)

    bent,red,blue = draw(1,0),draw(1,.78),draw(1,-.78)
    for frame in (bent,red,blue,draw(1,.78,(68.,76.)),draw(1,-.78,(76.,68.))):
        for region in (slice(None,144),slice(245,315),slice(416,None)):
            assert np.array_equal(frame[:,region],original[:,region])
        assert np.all(frame[:,:,:3] <= frame[:,:,3:]+1)
    print('PASS  foreground · sharp center, untouched neighbours and premultiplied alpha ·',mode)

    # Measure the horizontal center of mass of each outer ring stroke.
    # A mirrored region on the right lets the same test cover both ends.
    def centroid(image):
        alpha = image[36:49,140:185,3].sum(axis=0)
        assert alpha.sum()>0
        return np.average(np.arange(len(alpha)),weights=alpha)
    # Glass bending scales the lift applied to foreground glyphs. Even at
    # nonzero Prism strength the zero end must preserve all RGBA samples.
    assert np.array_equal(draw(0.,.78),original)
    sweep=[draw(lift,0.) for lift in (0.,.25,.50,.75,1.)]
    for image in sweep:
        assert np.array_equal(image[:,245:315],original[:,245:315])
    for direction in (1,-1):
        positions=[centroid(frame[:,::direction]) for frame in sweep]
        assert np.max(np.diff(positions))<-.5,positions
    print('PASS  glass bending · no shift at zero and increasing displacement on both sides ·',mode)
    for step in (1,-1):
        off = original[:,::step]
        on = bent[:,::step]
        assert centroid(off) - centroid(on) > .75
        delta = np.abs(on[:,:,3]-off[:,:,3])
        assert np.count_nonzero(delta[18:66,140:205]>10)>50
        assert np.count_nonzero(delta[71:103,140:205]>10)>20
    print('PASS  foreground · ring and letter bend at both curved ends ·',mode)

    assert np.ptp(bent[:,:,:3],axis=2).max()<=1
    def fringe(frame):
        return frame[:,:,0]-frame[:,:,2]
    for region in (slice(140,205),slice(355,420)):
        a,b = fringe(red)[:,region],fringe(blue)[:,region]
        assert np.count_nonzero(np.abs(a)>4)>20
        assert np.count_nonzero(np.abs(b)>4)>20
        assert np.count_nonzero((a>4)&(b< -4) | (a< -4)&(b>4))>10
    print('PASS  foreground · optional color split and directional reversal ·',mode)

for night in (False,True):
    check_nav_ink(night)

# Each background below feeds the real glass shader exactly once.
def nav_paint(image, kind, w, h, pad, d):
    b=optics_builder()
    b.setChild('scene',image.makeShader(samplingOptions=skia.SamplingOptions(skia.FilterMode.kLinear)))
    b.setUniform('geom',[float(w),float(h),1000.*d,float(pad)])
    b.setUniform('look',[d,{1:.78,2:.75,3:.9}[kind],0.])
    b.setUniform('optical',[-.6,-.8,0.,0.])
    b.setUniform('navigation',float(kind))
    b.setUniform('liquid',[0.,.6])
    b.setUniform('prism',[.7,0.])
    b.setUniform('definition',0.)
    return skia.Paint(Shader=b.makeShader())

def gaussian(image, sigma):
    if not sigma:
        return image
    layer=skia.Surface(image.width(),image.height())
    blur=skia.ImageFilters.Blur(sigma,sigma,skia.TileMode.kClamp)
    layer.getCanvas().drawImage(image,0,0,skia.SamplingOptions(),skia.Paint(ImageFilter=blur))
    return layer.makeImageSnapshot()

# Legacy shared-radius overload.
def optional_nav_blur(density):
    d=float(density)
    w,h,pad=[round(n*d) for n in (140,64,40)]
    W,H=w+2*pad,h+2*pad
    s=skia.Surface(W,H)
    c=s.getCanvas()
    c.clear(0xff175ee0)
    for i in range(-3,20):
        c.drawRect(skia.Rect.MakeXYWH(pad+i*16*d,0,2*d,H),skia.Paint(Color=0xffffffff))
    raw=s.makeImageSnapshot()
    mid=np.s_[pad+h//2-3:pad+h//2+3,pad+round(24*d):pad+round(120*d),:3]
    def center(img):
        return img.toarray(colorType=skia.ColorType.kRGBA_8888_ColorType)[mid].astype(int)
    def draw(image,kind):
        c.clear(0)
        c.drawPaint(nav_paint(image,kind,w,h,pad,d))
        return center(s.makeImageSnapshot())
    energy=[]
    for radius in (0.,1.,3.,6.,9.,12.,0.):
        image=gaussian(raw,radius*d)
        track=draw(image,1)
        tab=draw(image,2)
        assert np.array_equal(track,center(image)) and np.array_equal(tab,track)
        assert np.array_equal(draw(raw,3),center(raw))
        energy.append(float(tab[:,:,0].std()))
    assert energy[0]==energy[-1] and energy[0]>energy[1]>energy[2]>energy[3]
    assert max(energy[4:6]) < .05*energy[0], energy
    print('PASS  optional dock blur · 0 to 12 dp and back · matching lens and tray ·',density,'px/dp')

for density in (1.,2.,2.625,3.):
    optional_nav_blur(density)

# The original scene is shared, not the tray's already filtered output.
# Overlay the tab on top of the tray, then sample the final composite.
# Compare padded per-plate crops with a single full-scene Gaussian for
# each requested value. Kotlin tests cover routing and the Solid bypass.
def independent_nav_blur(d, lens):
    px=lambda n: round(n*d)
    w,h=px(448),px(144)
    stage=skia.Surface(w,h)
    canvas=stage.getCanvas()
    canvas.clear(0xff175ee0)
    line=skia.Paint(Color=0xffffffff,StrokeWidth=d,AntiAlias=True)
    for x in range(0,w,px(16)):
        canvas.drawLine(x,0,x,h,line)
    for y in range(0,h,px(16)):
        canvas.drawLine(0,y,w,y,line)
    scene=stage.makeImageSnapshot()
    reference={r:gaussian(scene,r*d).toarray() for r in (0,3,6,12)}
    def plate(kind, radius, left, top, width, height):
        x,y,a,b=map(px,(left,top,width,height))
        pad=int(np.ceil((3*radius+2)*d))
        crop=scene.makeSubset(skia.IRect.MakeXYWH(x-pad,y-pad,a+2*pad,b+2*pad))
        source=gaussian(crop,radius*d)
        canvas.save()
        canvas.translate(x-pad,y-pad)
        rect=skia.Rect.MakeXYWH(pad,pad,a,b)
        canvas.clipRRect(skia.RRect.MakeRectXY(rect,b/2,b/2),doAntiAlias=True)
        if lens:
            canvas.drawPaint(nav_paint(source,kind,a,b,pad,d))
        else:
            # At zero the bubble still needs to restore the sharp source
            # if the tray below is blurred, even with no runtime shader.
            canvas.drawImage(source,0,0)
        canvas.restore()

    track=np.s_[px(60):px(84),px(65):px(118)]
    tab=np.s_[px(60):px(84),px(157):px(211)]
    search=np.s_[px(62):px(82),px(361):px(389)]
    # Negative controls: a pass-through bubble and a second blur both
    # produce visibly different pixels in the tested portion of the grid.
    extra=gaussian(gaussian(scene,3*d),3*d).toarray()
    assert np.max(abs(reference[0][tab].astype(int)-reference[6][tab]))>100
    assert np.max(abs(reference[3][tab].astype(int)-extra[tab]))>4
    for nav,bubble in ((0,0),(6,0),(0,6),(3,6),(6,3),(3,3),(12,0),(0,12),(0,0)):
        canvas.drawImage(scene,0,0)
        plate(1,nav,40,40,288,64)
        plate(2,bubble,138,44,92,56)
        plate(3,0,344,40,64,64)
        frame=stage.makeImageSnapshot().toarray()
        for area,radius,name in ((track,nav,'tray'),(tab,bubble,'bubble'),(search,0,'search')):
            diff=np.abs(frame[area].astype(int)-reference[radius][area])
            assert diff.max()==0,(name,d,lens,nav,bubble,diff.max())
    print('PASS  independent tray and bubble · single pass · clear Search ·',
          'Lens' if lens else 'Blur',d,'px/dp')

for density in (1.,2.,2.625,3.):
    for lens in (False,True):
        independent_nav_blur(density,lens)

# Encode source coordinates in red/green and leave blue at zero. On a
# floating point surface, blue is now the white rim's weight. Remove that
# light to measure the actual shader sampling locations in physical pixels.
def coordinate_probe(d):
    w,h,pad=112*d,56*d,4*d
    W,H=w+2*pad,h+2*pad
    rgba=skia.ColorType.kRGBA_F32_ColorType
    alpha=skia.AlphaType.kPremul_AlphaType
    surface=skia.Surface.MakeRaster(skia.ImageInfo.Make(W,H,rgba,alpha))
    c=surface.getCanvas()
    image=np.zeros((H,W,4),dtype=np.float32)
    image[...,0]=(np.arange(W)+.5)/W
    image[...,1]=(np.arange(H)[:,None]+.5)/H
    image[...,3]=1.
    src=skia.Image.fromarray(image,colorType=rgba,alphaType=alpha)
    builder=optics_builder()
    builder.setChild('scene',src.makeShader(
        samplingOptions=skia.SamplingOptions(skia.FilterMode.kLinear)))
    builder.setUniform('geom',[float(w),float(h),1000.,float(pad)])
    builder.setUniform('navigation',2.)
    builder.setUniform('look',[float(d),.75,0.])
    builder.setUniform('optical',[-.60,-.80,0.,0.])
    builder.setUniform('prism',[0.,0.])
    builder.setUniform('definition',0.)

    def render(flow, contour=(0.,0.)):
        builder.setUniform('liquid',[0.,float(flow)])
        builder.setUniform('contour',list(contour))
        c.clear(0)
        c.drawPaint(skia.Paint(Shader=builder.makeShader()))
        out=surface.makeImageSnapshot().toarray(colorType=rgba,alphaType=alpha)[pad:-pad,pad:-pad]
        light=out[:,:,2]
        rays=(out[:,:,:2]-light[:,:,None])/(1.-light[:,:,None])
        return rays*np.array([W,H])-pad,light

    still,shine=render(0.)
    # The central straight section of the upper bevel has a vertical
    # normal. Remove the reflected light and measure the Snell projection
    # against its independent trigonometric solution in physical pixels.
    depth=np.arange(9*d)+.5
    t=depth/(9*d)
    incident=np.arctan(1.25*(1.-t)**3*(1.+3.*t))
    transmitted=np.arcsin(np.sin(incident)/1.50)
    projected=depth+(9*d)*1.34*.75*np.tan(incident-transmitted)
    assert np.max(abs(still[:9*d,w//2,1]-projected)) < .02
    print('PASS  projected Snell coordinates match physical pixels ·',d,'px/dp')
    flips=[]
    for v in (-1.,0.,1.):
        rays,light=render(v)
        x=rays[h//2,:9*d+3,0]
        step=np.diff(x)
        # The ray advances continuously, slows around the first third
        # and rejoins the original scene with unit local magnification.
        assert step[0]>.70 and .20<step.min()<.55 and np.max(step)<1.02,step
        assert 2*d<=step.argmin()<=4*d,step
        assert np.min(step[9*d-2:])>.94,step
        # A rounded join tapers the change in the normal over several
        # pixels on either side of the tangent point of each end cap.
        for join in (h//2,w-h//2):
            tangent=rays[d,join-2:join+2,0]
            assert np.max(abs(np.diff(tangent,n=2)))<.055,tangent
        flips.append((x[2*d],light[h//2,3*d],light[h//2,-1-3*d]))
    l,mid,r=flips
    assert l[0]>mid[0]>r[0] and abs(l[0]+r[0]-2*mid[0])<.01,flips
    assert l[1]>r[1]+.025 and r[2]>l[2]+.025,flips
    print('PASS  continuous edge sampling, smooth cap joins and moving caustic ·',d,'px/dp')

    # Move the pinched silhouette while holding the optical velocity at
    # zero. The waist and trailing lobe must shift the actual sampled rays.
    # The opposite lobe stays round. The reflection itself is removed above.
    right,_=render(0.,(.9,.95))
    left,_=render(0.,(-.9,.95))
    core=np.s_[20*d:36*d,20*d:-20*d]
    for frame in (right,left):
        assert np.array_equal(frame[core],still[core])
        assert np.min(frame[7*d:9*d,50*d:62*d,1] - still[7*d:9*d,50*d:62*d,1]) > 0.35*d
    for moved,other in ((right,left),(left[:,::-1],right[:,::-1])):
        cap=np.s_[8*d:11*d,15*d:18*d,1]
        assert np.mean(moved[cap]-other[cap])>.30*d
    # Reflecting the geometry and reversing direction should mirror the
    # same optical map, even though the white light is asymmetric.
    strip=np.s_[7*d:12*d,14*d:-14*d]
    mirror=left[:,::-1][strip].copy()
    mirror[:,:,0]=w-mirror[:,:,0]
    assert np.max(np.abs(right[strip]-mirror))<.01
    print('PASS  moving contour, reversed end caps, refracting waist and sharp core ·',d,'px/dp')

for density in (2,4):
    coordinate_probe(density)

# Shared controls sample the motion of their own surface. A synthetic
# checkerboard exercises both axes, even on a display with no text fonts.
def shared_prism(kind, label):
    d=2.
    w,h,pad=284,144,20
    W,H=w+2*pad,h+2*pad
    fmt=skia.ColorType.kRGBA_8888_ColorType
    surface=skia.Surface(W,H)
    canvas=surface.getCanvas()
    y,x=np.mgrid[:H,:W]
    tiles=((x//6 + y//6) % 2).astype(np.uint8)
    panel=label=='menu'
    lens=label=='magnifier'
    def draw(vector, amplitude=210, refraction=1.):
        pixels=np.full((H,W,4),255,dtype=np.uint8)
        pixels[:,:,:3]=(120. + amplitude * (tiles-.5)).astype(np.uint8)[:,:,None]
        image=skia.Image.fromarray(pixels,colorType=fmt)
        b=optics_builder(refraction)
        b.setChild('scene',image.makeShader(samplingOptions=skia.SamplingOptions(skia.FilterMode.kLinear)))
        b.setUniform('geom',[float(w),float(h),72.,float(pad)])
        b.setUniform('navigation',float(kind))
        b.setUniform('look',[d,.84,0.])
        b.setUniform('optical',[-.6,-.8,.20 if lens else 0.,.26 if panel else 0.])
        b.setUniform('liquid',[float(panel),0.])
        b.setUniform('prism',list(map(float,vector)))
        b.setUniform('definition',0.)
        canvas.clear(0)
        canvas.drawPaint(skia.Paint(Shader=b.makeShader()))
        return surface.makeImageSnapshot().toarray(colorType=fmt)[pad:-pad,pad:-pad].astype(np.int16)
    depth=capsule_depth(w,h)
    inside=depth>=d*(12 if lens else 9)
    band=(depth>0.) & ~inside
    base=draw((0.,0.))
    flat=draw((0.,0.),refraction=0.)
    moved=[]
    for vector in ((.86,0.),(-.86,0.),(0.,.86)) if kind!=2 else ((.86,0.),(-.86,0.)):
        frame=draw(vector)
        assert np.array_equal(frame[inside],base[inside]),label
        assert np.array_equal(frame[:,:,3],base[:,:,3]),label
        assert np.array_equal(draw(vector,refraction=0.),flat),label
        assert np.array_equal(frame[depth<-1.],base[depth<-1.]),label
        chroma=np.ptp(frame[band,:3],axis=1)
        assert np.max(chroma)>35 and np.mean(chroma>8)>.035,(label,chroma.max(),np.mean(chroma>8))
        moved.append(frame)
    assert np.count_nonzero(np.abs(moved[0]-moved[1])>16)>w,label
    # Detail weighting should suppress checker noise on the glass.
    # Omit the narrow specular highlight from the measurement.
    detail=(depth>4.*d)&(depth<6.*d)
    def fringe(amplitude):
        rgb=draw((.86,0.),amplitude=amplitude)[detail,:3]
        return np.ptp(rgb,axis=1).mean()
    strong=fringe(210)
    weak=fringe(20)
    assert strong > 8*weak and strong>1.0,(label,strong,weak)
    print('PASS  shared Prism ·',label,'· edge contrast, directional reversal, clear center and zero refraction')

for kind,label in [(2,'navigation'),(4,'button'),(1,'menu'),(0,'magnifier')]:
    shared_prism(kind,label)
# The indicator never defines the rail silhouette. Compare the opaque
# footprint and refracted grid detail on both edges of the track itself.
def check_track_waist(d):
    w,h,pad=[round(x*d) for x in (294,66,6)]
    W,H=w+2*pad,h+2*pad
    c=skia.Surface(W,H)
    canvas=c.getCanvas()
    canvas.clear(0xff3659a2)
    line=skia.Paint(Color=0xffffffff,StrokeWidth=max(1.,d),AntiAlias=True)
    for y in range(pad, H, round(4*d)):
        canvas.drawLine(0,y+.5,W,y+.5,line)
    image=c.makeImageSnapshot()
    def draw(center,depth,refraction=1.):
        b=optics_builder(refraction)
        b.setChild('scene',image.makeShader(samplingOptions=skia.SamplingOptions(skia.FilterMode.kLinear)))
        b.setUniform('geom',[float(w),float(h),1000.*d,float(pad)])
        b.setUniform('look',[float(d),.78,0.])
        b.setUniform('navigation',1.)
        b.setUniform('optical',[-.6,-.8,0.,0.])
        b.setUniform('liquid',[0.,0.])
        b.setUniform('prism',[0.,0.])
        b.setUniform('definition',0.)
        b.setUniform('waist',[center*d,107.*d,depth*d])
        canvas.clear(0)
        canvas.drawPaint(skia.Paint(Shader=b.makeShader()))
        return c.makeImageSnapshot().toarray()[pad:pad+h,pad:pad+w].astype(int)
    rest=draw(0.,0.)
    for cx in (56.,147.,238.):
        active=draw(cx,9.)
        flat=draw(cx,9.,0.)
        mask=active[:,:,3]>0
        assert (mask <= (rest[:,:,3]>0)).all()
        assert np.array_equal(mask,mask[::-1])
        x=(np.arange(w)+.5)/d
        far=np.abs(x-cx)>107.
        assert np.array_equal(active[:,far],rest[:,far])
        top=mask.argmax(axis=0)
        target=9.*np.maximum(0,1.-((x-cx)/107.)**2)**3
        straight=(x>34.)&(x<260.)
        assert abs(top[straight]+1.-target[straight]*d).max()<=1.1
        delta=np.max(np.abs(active-flat),axis=2)[:,np.abs(x-cx)<30.]
        assert delta[:h//2].max()>8 and delta[h//2:].max()>8
        assert np.all(delta[abs(np.arange(h)+.5-h*.5)<10*d,:]==0)
    print('PASS  track contracts inward only · both edges · three centers ·',d,'px/dp')
for d in (1.,2.,2.625,3.):
    check_track_waist(d)

# Directly test the vector returned by the production shader's material
# function against an independent trigonometric reference. The third
# channel is the derivative of tan(i-t) with respect to IOR.
def optical_material_probe():
    material = source[source.index("float3 glassRay("):source.index("half4 main(")]
    probe = skia.RuntimeEffect.MakeForShader(material + """
    half4 main(float2 xy) {
        return half4(half3(glassRay((xy.x-0.5)*1.25/256.0)),1.0);
    }
    """)
    fmt = skia.ColorType.kRGBA_F32_ColorType
    alpha = skia.AlphaType.kPremul_AlphaType
    surface = skia.Surface.MakeRaster(skia.ImageInfo.Make(257, 1, fmt, alpha))
    surface.getCanvas().drawPaint(skia.Paint(Shader=skia.RuntimeShaderBuilder(probe).makeShader()))
    result = surface.makeImageSnapshot().toarray(colorType=fmt,alphaType=alpha)[0,:,:3]
    angle = np.arctan(np.linspace(0., 1.25, 257))
    def bend(ior):
        return np.tan(angle-np.arcsin(np.sin(angle)/ior))
    slope = (bend(1.50001)-bend(1.49999))/.00002
    reflection = .04+.96*(1.-np.cos(angle))**5
    assert np.isfinite(result).all()
    assert np.max(abs(result[:,0]-bend(1.5))) < .0005
    assert np.max(abs(result[:,1]-reflection)) < .0005
    assert np.max(abs(result[:,2]-slope)) < .0005
    print('PASS  glass material · 257 incident slopes · Snell, Schlick and chromatic sensitivity')
optical_material_probe()

# A completely flat input has no spectral detail to separate. The colored
# rays of a moving lens or menu must leave neutral pixels neutral.
def neutral_motion_probe():
    w,h,pad=256,136,12
    surface=skia.Surface(w+2*pad,h+2*pad)
    canvas=surface.getCanvas()
    canvas.clear(0xff888888)
    src=surface.makeImageSnapshot()
    for kind,panel,zoom in [(0,0,.27),(1,1,.032),(2,0,0.),(4,0,0.)]:
        b=optics_builder()
        b.setChild('scene',src.makeShader())
        b.setUniform('geom',[float(w),float(h),68.,float(pad)])
        b.setUniform('navigation',float(kind))
        b.setUniform('look',[2.,1.,0.])
        b.setUniform('optical',[-.6,-.8,zoom,0.])
        b.setUniform('prism',[.8,-.6])
        b.setUniform('liquid',[float(panel),.8])
        canvas.clear(0)
        canvas.drawPaint(skia.Paint(Shader=b.makeShader()))
        out=surface.makeImageSnapshot().toarray()
        assert np.ptp(out[:,:,:3],axis=2).max()<=1,kind
    print('PASS  no moving rainbow wash on neutral loupe, menu, tab or button')
neutral_motion_probe()
