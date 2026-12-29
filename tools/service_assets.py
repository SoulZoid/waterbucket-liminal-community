"""Original modular finishes and overhead services. Run after plant_assets.py."""
from plant_assets import ROOT, PARTS, Model
import json
import random
from PIL import Image, ImageDraw

def finish(name, base, divisions=1):
    image = Image.new('RGB', (128, 128), base)
    draw = ImageDraw.Draw(image)
    pitch = 128 // divisions
    for x in range(0,128,pitch):
        for y in range(0,128,pitch):
            draw.rectangle((x,y,x+pitch-1,y+pitch-1),outline='#454d50')
            draw.rectangle((x+1,y+1,x+pitch-2,y+pitch-2),outline='#bfc6c2')
            if name.startswith('access'):
                for a in (5,pitch-6):
                    for b in (5,pitch-6):
                        draw.ellipse((x+a-1,y+b-1,x+a+1,y+b+1),fill='#646c6a')
            if name in ('access_return','air_handler'):
                for i in range(8,pitch-8,5):
                    draw.rectangle((x+8,y+i,x+pitch-9,y+i+3),fill='#293332')
                    draw.line((x+8,y+i+3,x+pitch-9,y+i+3),fill='#9ca9a8')
                draw.rectangle((x+pitch//2-1,y+6,x+pitch//2+1,y+pitch-6),fill='#727f81')
            if name == 'patch_riser':
                for i in range(12,120,12):
                    draw.rectangle((i,1,i+6,126),fill='#222d32')
                    draw.line((i,1,i,126),fill='#838e8d')
                for i in (18,100):
                    draw.rectangle((3,i,124,i+6),fill='#818985')
                    draw.line((3,i,124,i),fill='#bbc6bc')
    rng = random.Random(name)
    for i in range(128):
        for j in range(128):
            v = int(rng.gauss(0,3))
            image.putpixel((i,j),tuple(c+v for c in image.getpixel((i,j))))
    image.save(ROOT/'textures/block'/f'{name}.png')
    key='waterbucket_liminal:block/'+name
    for path,obj in [('models/block',dict(parent='minecraft:block/cube_all', textures=dict(all=key))),
                     ('blockstates',dict(variants={'':dict(model=key)}))]:
        (ROOT/path/(name+'.json')).write_text(json.dumps(obj,indent=2)+'\n')

def ladder(drop):
    m=Model()
    for z in (4,11.5):
        m.box('steel',(0,8,z,16,10,z+.5),solid=True)
        m.box('nickel',(0,10,z,16,10.2,z+.5))
        m.box('steel',(7.8,10.2,z,8.2,16,z+.5),solid=True)
    for x in (1,5,9,13):
        m.box('nickel',(x,8,4.5,x+.65,8.5,11.5))
    for i,color in enumerate(('seal','conduit','graphite','seal')):
        z=5.5+1.6*i
        m.pipe(0,0,16,9.1,z,.59,color)
        if drop:
            m.pipe(1,0,9.1,6.4+i*.88,z,.41,color)
    if drop:
        m.box('graphite',(5,0,4,11,1.3,12),solid=True)
        m.box('steel',(5.6,4,4.6,10,4.55,11.2))
    m.write('data_drop' if drop else 'data_bridge')

def ventilated_rack(top):
    """Reuse the existing rack chassis and collision, adding vents, latches and status LEDs."""
    suffix = 'top' if top else 'base'
    chassis = 'rack_' + suffix
    source = json.loads((ROOT/'models/block'/('plant_'+chassis+'.json')).read_text())
    geometry = json.loads((ROOT/'plant_geometry.json').read_text())
    m = Model()
    m.boxes = next(part['boxes'] for part in geometry if part['id'] == chassis)
    m.elements = source['elements']
    m.materials = source['textures']
    for element in m.elements:
        if element['from'][0] == 12.4:
            element['light_emission'] = 10
            for face in element['faces'].values():
                face['texture'] = '#signal'
    m.materials['signal'] = 'waterbucket_liminal:block/plant_signal'
    for x in (1.45,14.3):
        m.box('seal',(x,0,2,x+.25,16,14))
        m.box('graphite',(x-.04,.25,2.2,x+.29,15.75,13.8))
        for y in range(5):
            h = (11 if top else 2) + y*.65
            m.box('seal',(x-.09,h,3,x+.34,h+.36,13))
        h = 1 if top else 14
        m.box('steel',(x-.1,h,4,x+.35,h+.55,5.6))
    m.box('seal',(2,0,15,14,16,15.15))
    for x in (2.1,13.45):
        m.box('steel',(x,0,15.15,x+.45,16,15.4))
    for y in range(1,16,2):
        m.box('graphite',(3,y,15.15,13,y+1,15.36))
    m.write('switch_'+suffix)

def switch_finish(name, base):
    image = Image.new('RGB',(128,128),base)
    d = ImageDraw.Draw(image)
    if name == 'blockwork':
        for j in range(5):
            for i in range(-1,3):
                x = i*64 + (j%2)*32
                y = j*32
                d.rectangle((x,y,x+63,y+31),outline='#6d7068')
                d.line((x+2,y+30,x+62,y+30),fill='#b9bbac')
    elif name == 'switch_mat':
        for x in range(1,128,4):
            d.line((x,0,x,127),fill='#181c1c')
        d.rectangle((0,0,127,127),outline='#3e4140')
    elif name == 'switch_deck':
        for x in range(0,128,32):
            d.rectangle((x,0,x+6,127),fill='#474746')
            d.line((x+7,0,x+7,127),fill='#898679')
    elif name == 'switch_frame':
        for x in (1,119):
            d.rectangle((x,0,x+6,127),fill='#505351')
            for y in (8,119):
                d.ellipse((x+1,y,x+5,y+4),fill='#b4b1a3')
    else:
        d.rectangle((0,0,127,127),outline='#664d43')
    rng=random.Random(name)
    for y in range(128):
        for x in range(128):
            var=int(rng.gauss(0,6 if name == 'switch_slab' else 3))
            image.putpixel((x,y),tuple(c+var for c in image.getpixel((x,y))))
    finish(name,base)
    image.save(ROOT/'textures/block'/f'{name}.png')

def busway():
    # The cast junction body joins each face to the common centre of the conduit run.
    for part,ports in {'tap':'NSD','end':'ND','blank':'NS','cap':'N','left':'SE',
                       'right':'SW','branch':'WED','tee':'WEN','straight':'WE','bend':'SD'}.items():
        m=Model()
        m.box('steel',(4.8,7.6,4.8,11.2,12.4,11.2),solid=True)
        m.box('nickel',(5,7.35,5,11,7.6,11))
        m.box('steel',(7.4,12.4,7.4,8.6,16,8.6),solid=True)
        for i,mat in enumerate(('steel','burgundy','steel')):
            offset=6+2*i
            for p in ports:
                if p=='D':
                    m.pipe(1,0,8,offset,8,.68,mat)
                    if i==0: m.box('graphite',(5,0,6.6,11,1,9.4),solid=True)
                else:
                    a,b = (0,5) if p in 'NW' else (11,16)
                    if p in 'NS':m.pipe(2,a,b,offset,10,.68,mat)
                    else:m.pipe(0,a,b,10,offset,.68,mat)
        m.write('bus_'+part)
    m=Model()
    m.box('steel',(2,.1,.1,14,10,4),solid=True)
    m.box('enamel',(2.5,.25,4,13.5,9.75,4.4))
    for x in (6,8,10):
        m.pipe(1,12,16,x,8,.68,'steel')
        m.pipe(2,2,8.65,x,12,.68,'steel')
        m.pipe(1,0,12,x,2,.68,'steel')
    m.box('seal',(3,6,4.4,13,8,5))
    m.box('ochre',(3.5,6.25,5,12.5,7.75,5.2))
    m.elements[-1]['light_emission'] = 10
    m.write('bus_feed')
    for top in (False, True):
        m=Model()
        m.box('steel',(.4,0,1,15.6,16,15.6),solid=True)
        m.box('graphite',(1,1,.7,15,15,1))
        for j in range(10):
            m.box('steel',(1.1,1.1+j*1.4,.3,14.9,1.8+j*1.4,.7))
        if top:
            m.box('enamel',(.8,4,.12,7,12,.3))
            m.box('seal',(1.6,7,.06,6.1,11,.12))
            m.box('ivory',(2,7.5,.03,5.7,10.5,.06))
            m.box('graphite',(4,8,.01,4.18,10,.03))
            for x in (2.4,4.8):
                m.box('burgundy',(x,5,.06,x+1,6,.12))
        m.write('transformer_top' if top else 'transformer_base')

if __name__ == '__main__':
    switch_finish('blockwork',(156,158,146))
    switch_finish('switch_mat',(50,54,53))
    switch_finish('switch_deck',(99,99,94))
    switch_finish('switch_frame',(96,102,98))
    switch_finish('switch_slab',(133,96,82))
    busway()
    finish('access_panel',(174,179,173),2)
    finish('access_replacement',(145,155,153),2)
    finish('access_return',(145,154,153),2)
    finish('air_handler',(107,118,118))
    finish('service_liner',(150,161,161))
    finish('patch_riser',(52,64,66))
    finish('tech_grid',(140,148,146),2)
    Image.new('RGB',(16,16),(107,208,148)).save(ROOT/'textures/block/plant_signal.png')
    ventilated_rack(False)
    ventilated_rack(True)
    ladder(False)
    ladder(True)
    registry=ROOT/'plant_geometry.json'
    existing=[p for p in json.loads(registry.read_text()) if p['id'] not in {q['id'] for q in PARTS}]
    registry.write_text(json.dumps(existing+PARTS,indent=2)+'\n')
