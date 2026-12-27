from pathlib import Path
import sys,json,re,yaml,shutil,collections
c=Path(sys.argv[1])
u=c/'src/main'
ns='kaleidoscope_chinesefood'
N=ns+':'
K='kaleidoscopecookery:'
M='minecraft:'
assets=u/'resources/assets'/ns
recipes=u/'resources/data'/ns/'recipe'
out=Path('catalog/chinesefood')
def write(path,data):
    f=out/path
    f.parent.mkdir(parents=True,exist_ok=True)
    f.write_text(yaml.safe_dump(data,allow_unicode=True,sort_keys=False,width=150),encoding='utf8')
def copy(path):
    f=out/'assets'/ns/path
    f.parent.mkdir(parents=True,exist_ok=True)
    shutil.copyfile(assets/path,f)
def load(f):return json.loads(f.read_text(encoding='utf8'))
write('index.yml',dict(namespace=ns,version='0.1.0',author='33444_dirges,ydxc2009,Nicoppara'))
(out/'licenses').mkdir(exist_ok=True)
for f in c.glob('LICENSE*'):shutil.copyfile(f,out/'licenses'/f.name)
(out/'licenses/source.txt').write_text('https://github.com/Dobelring/KaleidoscopeChineseFood-Refabricated/tree/571b539d4ed48682360fd247a85b088830aab7ae\nArtwork CC BY-NC-ND 4.0, see LICENSE-ASSETS\n')
for f in [*(assets/'lang').glob('*.json'),*assets.rglob('lava_swim.png')]:copy(f.relative_to(assets))
lang=load(assets/'lang/zh_cn.json')
items={}
effects={}
models={}
def add(name):
    texture=name.removeprefix('enchanted_')
    copy('textures/item/'+texture+'.png')
    key=next((k for k in lang if k in ('item.'+ns+'.'+name,'block.'+ns+'.'+name)),None)
    assert key,name
    data={'item_name':'<!i><white><lang:'+key+'>'}
    items[N+name]=dict(material=M+'nether_brick',texture=N+'item/'+texture,data=data)
    return data
def effect(name,entries):
    if entries:effects[N+name]={'duration-unit':'ticks','levels':{'1':entries}}
def edible(d,n,s,a,remain,anim='eat'):
    d['components']={M+'consumable':dict(consume_seconds=1.6,animation=anim,sound=M+'entity.generic.'+anim),
                     M+'food':dict(nutrition=n,saturation=s,can_always_eat=a)}
    if remain:
        d['use_remainder']=dict(id=remain,count=1)
        d['components'][M+'max_stack_size']=16
def model(key,path):
    copy('models/block/'+path+'.json')
    models['show:chinese_'+key]=dict(material=M+'nether_brick',model=dict(type=M+'model',path=N+'block/'+path))
src=next(u.rglob('ModItems.java')).read_text(encoding='utf8')
foods=next(u.rglob('ModFoods.java')).read_text(encoding='utf8')
for key,v in re.findall(r'FoodProperties (\w+)\s*=\s*new Builder\(\)(.*?)\.build\(\);',foods,re.S):
    if key.endswith('_BLOCK') or key in ('FROZEN_BUN','CORN'):continue
    name=key.lower().removesuffix('_item')
    n=int(re.search(r'nutrition\((\d+)',v)[1])
    s=float(re.search(r'saturationModifier\(([\d.]+)',v)[1])
    remain=M+'bowl' if key.endswith('_ITEM') or re.search('"'+name+'".*BowlFoodOnlyItem',src) else None
    if name.startswith('yellow_croaker_'):remain=M+'flower_pot'
    if name.endswith('_skewer'):remain=M+'stick'
    edible(add(name),n,round(n*s*2,4),'alwaysEdible' in v,remain)
    entries=[]
    for typ,id,dur,amp in re.findall(r'(ModEffects|MobEffects)\.(\w+),\s*(\d+)(?:,\s*(\d+))?',v):
        id=id.lower()
        prefix=N if id=='lava_swim' else K if typ=='ModEffects' else M
        id=dict(damage_resistance='resistance',damage_boost='strength',dig_speed='haste',confusion='nausea').get(id,id)
        entries.append(dict(effect=prefix+id,duration=int(dur),amplifier=int(amp or 0)))
    assert len(entries)==v.count('new MobEffectInstance'),name
    effect(name,entries)
for name in 'salt salt_bucket dianhong_tea_bag raw_bamboo_steamed_egg raw_mooncake raw_steamed_rice_rolls mooncake_mold pickle_jar eggplant_seed golden_apple_platter enchanted_golden_apple_platter'.split():
    add(name)
items[N+'mooncake_mold']['data']['components']={M+'consumable':dict(consume_seconds=1.0,animation='bow',sound=M+'block.wood.hit',has_consume_particles=False),M+'max_stack_size':1}
items[N+'enchanted_golden_apple_platter']['data']['components']={M+'enchantment_glint_override':True}
for name,kind in [('pickle_jar','pickle'),('eggplant_seed','eggplant')]:
    settings=dict(template=K+'settings/metal_appliance',arguments=dict(solid=False,hardness=0.3))
    if kind=='eggplant':settings['overrides']=dict(is_randomly_ticking=True)
    state=dict(transparent=True,auto_state=dict(type='lower_tripwire',id='kaleidoscope:thin_entity_carrier'))
    items[N+name]['behavior']=dict(type='block_item',block=dict(settings=settings,state=state,behaviors=[dict(type=K+'kitchen_device',device=kind)]))
copy('textures/block/jar.png')
for id in ['jar_open','jar_close']:model(id,id)
for age in range(8):
    path='block/eggplant_crop_stage_'+str(age)
    copy('textures/'+path+'.png')
    models['show:chinese_eggplant_'+str(age)]=dict(material=M+'nether_brick',model=dict(type=M+'model',path=N+path,generation=dict(parent=M+'block/cross',textures=dict(cross=N+path))))
cups={}
for name,eff in [('dianhong_tea','tundra_strider'),('hk_milk_tea','hinder')]:
    edible(add(name),4,4,True,K+'empty_cup','drink')
    effect(name,[dict(effect=K+eff,duration=9600,amplifier=0)])
    path='teacup/'+('lapsang' if name=='dianhong_tea' else name)+'/count1_1'
    model(name,path)
    for tex in load(assets/('models/block/'+path+'.json'))['textures'].values():
        if tex.startswith(N):copy('textures/'+tex[len(N):]+'.png')
    cups[N+name]=dict(item=N+name,display_model=['show:chinese_'+name])
skewer='candied_golden_apple_skewer'
behavior=yaml.safe_load(Path('catalog/cookery/features/skewers/item.fruit_skewers.yml').read_text(encoding='utf8'))['items'][K+'candied_apple_skewer']['behavior']
behavior['furniture']['settings']['item']=N+skewer
items[N+skewer]['behavior']=behavior
copy('textures/block/'+skewer+'.png')
for f in (assets/'models/block/candied_skewers'/skewer).glob('*.json'):
    copy(f.relative_to(assets))
    models['show:'+skewer+'_'+f.stem]=dict(material=M+'nether_brick',model=dict(type=M+'model',path=N+'block/candied_skewers/'+skewer+'/'+f.stem))
copy('textures/block/plate/golden_apple_platter.png')
for i in range(5):
    model('platter_'+str(i),'plate/golden_apple_platter/golden_apple_platter_'+str(i))
for apple in ['golden_apple','enchanted_golden_apple']:
    id=N+apple+'_platter'
    variants={}
    cases=[]
    pools=[]
    for i in range(5):
        stage='ground' if not i else 'stage_'+str(i)
        variants[stage]=dict(elements=[dict(item='show:chinese_platter_'+str(4-i),scale=1,position='0,0.5,0')],
            hitboxes=[dict(type='interaction',interactive=True,width=0.875,height=[1.125,0.8125,0.8125,0.8125,0.375][i])])
        item=M+apple if i<4 else M+'bowl'
        drop=dict(type='drop_loot',loot=dict(pools=[dict(rolls=1,entries=[dict(type='item',item=item)])]))
        change=dict(type='set_furniture_variant',variant='stage_'+str(i+1)) if i<4 else dict(type='remove_furniture',drop_loot=False)
        cases.append(dict(when=stage,functions=[change,drop] if i<4 else [drop,change]))
        pools.append(dict(rolls=1,conditions=[dict(type='match_furniture_variant',variants=stage)],
            entries=[dict(type='item',item=id if not i else M+'bowl')]))
    items[id]['behavior']=dict(type='furniture_item',rules=dict(template=K+'furniture/rule_ground_any'),
        furniture=dict(settings=dict(item=id,hit_times=1),variants=variants,loot=dict(pools=pools),
        events=[dict(on='right_click',conditions=[dict(type=K+'can_eat_dish')],functions=[dict(type='when',source='<arg:furniture.variant>',cases=cases)])]))
write('features/dining/item.foods.yml',dict(items=items))
write('features/dining/item.displays.yml',dict(items=models))
write('features/dining/item.effects.yml',{K+'effects':effects})
write('features/index/category.catalog.yml',dict(categories={N+'catalog':dict(priority=89,name='森罗物语 · 国味',icon=N+'sichuan_wonton',conditions=[dict(type='permission',permission='jiujiu.ce.senluo')],list=list(items))}))

tags={'c:'+k:M+v for k,v in zip('eggs foods/raw_beef foods/raw_mutton foods/raw_chicken foods/raw_pork foods/cooked_pork crops/pumpkin raw_fishes raw_ham'.split(),'egg beef mutton chicken porkchop cooked_porkchop pumpkin cod porkchop'.split())}
tags.update({'c:'+k:K+v for k,v in zip('crops/rice foods/cooked_rice crops/lettuce crops/tomato crops/chilipepper raw_meats'.split(),'rice_panicle cooked_rice lettuce tomato red_chili raw_cut_small_meats'.split())})
tags.update({'c:crops/eggplant':N+'eggplant','c:salt':N+'salt',N+'douzhi':M+'wheat_seeds',M+'planks':M+'oak_planks'})
def mat(obj):
    if isinstance(obj,list):return mat(obj[0])
    if 'tag' in obj:return tags[obj['tag']]
    return obj['item'].replace('kaleidoscope_cookery:',K)
sections=collections.defaultdict(dict)
sections['tea_cup']=cups
for f in sorted(recipes.rglob('*.json')):
    a=load(f)
    result=a.get('result',{})
    r=result.get('id','')
    typ=a['type'].split(':')[1]
    if f.stem.startswith('sugar_syrup_'):continue
    if r not in items and typ!='chopping_board':continue
    id=N+typ+'_'+f.stem
    if typ in ('pot','stockpot') and not f.stem.endswith('_entity'):
        value=dict(result=r,carrier=mat(a['carrier']),perfect=dict(collections.Counter(map(mat,a['ingredients']))))
        if typ=='pot':value.update(stir_fry_count=a.get('stir_fry_count',3))
        else:value.update(liquid=[a.get('soup_base','minecraft:water')+'_bucket'],cooking_time=a.get('time',300))
        sections['pot_flex_foods' if typ=='pot' else 'stock_flex_foods'][id]=value
    elif typ in ('steamer','millstone'):
        value=dict(require=mat(a['ingredient']),result=r,result_count=result.get('count',1),cook=typ)
        if typ=='millstone':value.update(rotations=1)
        else:value.update(cooking_time=a['cook_tick'])
        sections['accurate_foods'][id]=value
    elif typ=='chopping_board':
        sections['chopping_board_raws'][id]=dict(require=mat(a['ingredient']),stage=a['cut_count'],mode='single',result=[K+'sashimi 4 100'])
    elif typ=='teapot':
        sections['teapot_result'][id]=dict(fluid=a['tea_fluid'],require=mat(a['ingredient'])+' '+str(a['ingredient_count']),result=r,time=a['time'])
    elif typ in ('smelting','smoking','campfire_cooking'):
        sections['recipes'][id]=dict(type=typ,category='food',ingredients=[mat(a['ingredient'])],time=a['cookingtime'],experience=a['experience'],result=result)
    elif typ=='crafting_shaped':
        sections['recipes'][id]=dict(type='shaped',category='misc',ingredients={k:mat(v) for k,v in a['key'].items()},pattern=a['pattern'],result=result)
    elif typ in ('crafting_shapeless','rice_bowl'):
        parts=[mat(a['ingredient']),K+'cooked_rice'] if typ=='rice_bowl' else list(map(mat,a['ingredients']))
        sections['recipes'][id]=dict(type='shapeless',category='misc',ingredients=parts,result=result)
for k,v in sections.items():
    write('features/cooking/recipe.'+k+'.yml',{k:v})
print(len(items),len(effects),{k:len(v) for k,v in sections.items()})
print(set(items)-set(re.findall(r"['\"]id['\"]: ['\"]("+N+r"\w+)",str(sections)))-{v.get('result') for vs in sections.values() for v in vs.values() if isinstance(v.get('result'),str)})
