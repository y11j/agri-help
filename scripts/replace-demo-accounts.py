"""Replace farmer/buyer demo data, with a full backup and one atomic transaction.
Keep the backend running. Products and photos are submitted through farmer APIs as PENDING.
Run with --per-province 1 or 3. --apply is required to change the database.
"""
from pathlib import Path
import argparse, base64, csv, datetime as dt, hashlib, json, os, shutil, subprocess, tempfile, uuid

ROOT = Path(__file__).resolve().parents[1]
ASSETS = ROOT / 'scripts/seed-assets'
PROVINCES = [
 ('11','beijing','北京'),('12','tianjin','天津'),('13','hebei','河北'),('14','shanxi','山西'),
 ('15','neimenggu','内蒙古'),('21','liaoning','辽宁'),('22','jilin','吉林'),('23','heilongjiang','黑龙江'),
 ('31','shanghai','上海'),('32','jiangsu','江苏'),('33','zhejiang','浙江'),('34','anhui','安徽'),
 ('35','fujian','福建'),('36','jiangxi','江西'),('37','shandong','山东'),('41','henan','河南'),
 ('42','hubei','湖北'),('43','hunan','湖南'),('44','guangdong','广东'),('45','guangxi','广西'),
 ('46','hainan','海南'),('50','chongqing','重庆'),('51','sichuan','四川'),('52','guizhou','贵州'),
 ('53','yunnan','云南'),('54','xizang','西藏'),('61','shaanxi','陕西'),('62','gansu','甘肃'),
 ('63','qinghai','青海'),('64','ningxia','宁夏'),('65','xinjiang','新疆')]
# The image filenames are UUIDs so normal product editing accepts these local files.
PRODUCTS = [
 ('apple','红苹果',1,3.2),('orange','鲜橙',1,2.8),('tomato','西红柿',2,2.1),
 ('potato','土豆',2,1.6),('corn','干玉米粒',3,1.4),('eggs','鸡蛋',4,5.6),('honey','农家蜂蜜',5,22.0)]
TAGS = [
 ('餐饮食堂','餐饮,食堂,蔬菜,粮油,蛋,西红柿,土豆'),
 ('鲜榨果汁','鲜榨,果汁,水果,苹果,鲜橙'),
 ('烘焙原料','烘焙,蛋,蜂蜜,苹果'),
 ('生鲜零售','生鲜超市,水果,蔬菜,苹果,西红柿,鸡蛋'),
 ('粮食加工','粮食加工,粮油,玉米'),
 ('社区团购','社区团购,水果,蔬菜,鸡蛋,土豆'),
 ('农产干货','干货批发,其他农产,蜂蜜,玉米'),
 ('酒店供应','酒店,餐饮,蔬菜,蛋,鲜橙'),
 ('水果批发','水果批发,苹果,鲜橙,水果'),
 ('健康食品','健康食品,蜂蜜,苹果,玉米')]

def sql_string(value):
    return "CONVERT(0x" + str(value).encode('utf-8').hex() + " USING utf8mb4) COLLATE utf8mb4_unicode_ci" if str(value) else "''"

def hash_password():
    salt = os.urandom(16)
    digest = hashlib.pbkdf2_hmac('sha256',b'12345678',salt,120000,32)
    return base64.b64encode(salt).decode()+':'+base64.b64encode(digest).decode()

def prepare(per_province):
    cities = json.loads((ROOT/'frontend/src/cities.json').read_text(encoding='utf-8'))
    accounts, listings = [], []
    for region_index,(prefix,pinyin,province) in enumerate(PROVINCES):
        region_cities = [r for r in cities if r[0].startswith(prefix)]
        assert region_cities, province
        for number in range(1,per_province+1):
            code,city,*_ = region_cities[(number-1)%len(region_cities)]
            username = f'{pinyin}{number}farmer'
            selected = [PRODUCTS[(region_index+number-1)%len(PRODUCTS)], PRODUCTS[(region_index+number+2)%len(PRODUCTS)]]
            tags = ','.join(p[1] for p in selected)
            phone = '1990000'+f'{len(accounts):04d}'
            accounts.append(dict(username=username,password='12345678',province=province,city=city,city_code=code,role='FARMER',name=f'{province}助农农户{number}',phone=phone,tags=tags))
            for slot,(key,name,category,base_price) in enumerate(selected):
                listings.append(dict(owner=username,name=name,category_id=category,origin=f'{province}·{city}',
                  quantity=600+region_index*120+number*250+slot*180,unit='斤',price=round(base_price*(0.85+((region_index*3+number+slot)%9)*0.045),2),
                  image_key=key,phone=phone,province=province))
            kind,tags=TAGS[(region_index*per_province+number-1)%len(TAGS)]
            accounts.append(dict(username=f'{pinyin}{number}buyer',password='12345678',province=province,city=city,city_code='',role='BUYER',
              name=f'{province}{kind}采购{number}',phone='1991000'+f'{len(accounts):04d}',tags=tags))
    return accounts,listings

def export_csv(accounts,listings):
    out=ROOT/'docs/演示数据';out.mkdir(parents=True,exist_ok=True)
    for filename,rows in [('账号清单.csv',accounts),('商品清单.csv',listings)]:
        with (out/filename).open('w',encoding='utf-8-sig',newline='') as f:
            writer=csv.DictWriter(f,fieldnames=list(rows[0]));writer.writeheader();writer.writerows(rows)

def build_sql(accounts):
    q=sql_string
    statements=['USE agri_help;','START TRANSACTION;',
      "CREATE TEMPORARY TABLE replace_users AS SELECT id FROM users WHERE role IN ('FARMER','BUYER');",
      'CREATE TEMPORARY TABLE replace_products AS SELECT id FROM products WHERE owner_id IN (SELECT id FROM replace_users);',
      'CREATE TEMPORARY TABLE replace_applications AS SELECT id FROM applications WHERE buyer_id IN (SELECT id FROM replace_users) OR product_id IN (SELECT id FROM replace_products);',
      'CREATE TEMPORARY TABLE replace_demands AS SELECT id FROM marketplace_demands WHERE buyer_id IN (SELECT id FROM replace_users);',
      "DELETE FROM marketplace_inbox WHERE recipient_id IN (SELECT id FROM replace_users) OR (kind='PRODUCT' AND target_id IN (SELECT id FROM replace_products)) OR (kind='APPLICATION' AND target_id IN (SELECT id FROM replace_applications)) OR (kind='DEMAND' AND target_id IN (SELECT id FROM replace_demands));",
      "DELETE m FROM marketplace_messages m JOIN users sender ON sender.id=m.sender_id JOIN users recipient ON recipient.id=m.recipient_id WHERE sender.role IN ('FARMER','BUYER') OR recipient.role IN ('FARMER','BUYER') OR m.product_id IN (SELECT id FROM replace_products);",
      'DELETE FROM marketplace_posts WHERE farmer_id IN (SELECT id FROM replace_users);',
      'DELETE FROM marketplace_demands WHERE id IN (SELECT id FROM replace_demands);',
      'DELETE FROM applications WHERE id IN (SELECT id FROM replace_applications);',
      'DELETE FROM reviews WHERE product_id IN (SELECT id FROM replace_products);',
      'DELETE FROM products WHERE id IN (SELECT id FROM replace_products);',
      'DELETE FROM marketplace_profiles WHERE user_id IN (SELECT id FROM replace_users);',
      'DELETE FROM users WHERE id IN (SELECT id FROM replace_users);']
    for a in accounts:
        values=[a['username'],hash_password(),a['name'],a['phone'],a['role']]
        statements.append('INSERT INTO users(username,password,name,phone,role) VALUES('+','.join(q(v) for v in values)+');')
        statements.append('INSERT INTO marketplace_profiles(user_id,tags,city_code) VALUES(LAST_INSERT_ID(),'+q(a['tags'])+','+q(a['city_code'])+');')
    statements+=['COMMIT;']
    return '\n'.join(statements)

def main():
    parser=argparse.ArgumentParser();parser.add_argument('--per-province',type=int,choices=[1,3],required=True);parser.add_argument('--apply',action='store_true');args=parser.parse_args()
    accounts,listings=prepare(args.per_province)
    print(json.dumps(dict(provinces=len(PROVINCES),farmers=len(accounts)//2,buyers=len(accounts)//2,products=len(listings),categories=len(set(p['category_id'] for p in listings))),ensure_ascii=True))
    if not args.apply:return
    for key, *_ in PRODUCTS:
        path=ASSETS/(key+'.jpg')
        if not path.is_file() or path.stat().st_size<1000:raise SystemExit('Missing verified image: '+key)
    config={}
    for line in (ROOT/'config/application-local.properties').read_text(encoding='utf-8-sig').splitlines():
        if '=' in line and not line.lstrip().startswith('#'):
            k,v=line.split('=',1);config[k.strip()]=v.strip()
    password=config.get('spring.datasource.password','').replace('\\','\\\\').replace('"','\\"')
    client=Path('D:/mysql-5.7.44-winx64/bin')
    stamp=dt.datetime.now().strftime('%Y%m%d-%H%M%S');backup=ROOT/'data/seed-backups'/stamp;backup.mkdir(parents=True)
    with tempfile.NamedTemporaryFile(mode='w',encoding='utf-8',suffix='.cnf',delete=False) as f:
        options=Path(f.name);f.write('[client]\nhost=localhost\nport=3306\nuser='+config.get('spring.datasource.username','root')+'\npassword="'+password+'"\ndefault-character-set=utf8mb4\n')
    try:
        with (backup/'agri_help-before-replacement.sql').open('wb') as f:
            subprocess.run([str(client/'mysqldump.exe'),'--defaults-extra-file='+str(options),'--single-transaction','--routines','--triggers','--databases','agri_help'],stdout=f,stderr=subprocess.PIPE,check=True)
        sql=build_sql(accounts)
        result=subprocess.run([str(client/'mysql.exe'),'--defaults-extra-file='+str(options),'--default-character-set=utf8mb4'],input=sql.encode('utf-8'),stdout=subprocess.PIPE,stderr=subprocess.PIPE)
        if result.returncode:raise RuntimeError(result.stderr.decode('utf-8',errors='replace'))
        export_csv(accounts,listings)
        import runpy
        runpy.run_path(str(ROOT/'scripts/submit-demo-products.py'))['submit_products'](accounts,listings)
        (backup/'result.json').write_text(json.dumps(dict(accounts=len(accounts),products=len(listings),created_at=stamp),indent=2),encoding='utf-8')
        print('Backup: '+str(backup));print('Applied successfully; account and product CSV files saved in docs/演示数据')
    finally:options.unlink(missing_ok=True)

if __name__=='__main__':main()
