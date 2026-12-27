"""Publish the local demo catalog through normal farmer APIs; never auto-approve."""
from pathlib import Path
import argparse, csv, datetime as dt, http.cookiejar, json, subprocess, tempfile, urllib.request, uuid
ROOT=Path(__file__).resolve().parents[1]
BASE='http://127.0.0.1:8080/api'

def request(session,path,body=None,method=None,content_type='application/json'):
    if body is not None and not isinstance(body,bytes):body=json.dumps(body,ensure_ascii=False).encode('utf-8')
    req=urllib.request.Request(BASE+path,data=body,method=method,headers={'Content-Type':content_type})
    with session.open(req,timeout=40) as response:
        data=response.read();return json.loads(data) if data else {}

def upload(session,key):
    path=ROOT/'scripts/seed-assets'/(key+'.jpg');boundary='AgriBoundary'+uuid.uuid4().hex
    body=(f'--{boundary}\r\nContent-Disposition: form-data; name="file"; filename="{key}.jpg"\r\nContent-Type: image/jpeg\r\n\r\n'.encode()+path.read_bytes()+f'\r\n--{boundary}--\r\n'.encode())
    return request(session,'/uploads',body,content_type='multipart/form-data; boundary='+boundary)['url']

def submit_products(accounts,listings):
    today=dt.date.today();end=today+dt.timedelta(days=90);result=[]
    for farmer in (a for a in accounts if a['role']=='FARMER'):
        session=urllib.request.build_opener(urllib.request.HTTPCookieProcessor(http.cookiejar.CookieJar()))
        user=request(session,'/auth/login',{'username':farmer['username'],'password':farmer['password']})
        assert user['role']=='FARMER'
        request(session,'/profile',{'name':user['name'],'phone':user['phone'],'tags':user.get('tags','').replace('新鲜',''),'city_code':user.get('city_code','')},method='PUT')
        for item in (p for p in listings if p['owner']==farmer['username']):
            photo=upload(session,item['image_key'])
            payload={k:item[k] for k in ['name','category_id','origin','quantity','unit','price','phone']}
            payload['name']=payload['name'].replace('新鲜','')
            payload.update(supply_start=str(today),supply_date=str(end),image=photo,
                reason='产地直供，支持按需对接，数量和价格以页面登记为准。演示商品，图片为对应农产品实物参考照片，非该农户现场拍摄。')
            created=request(session,'/products',payload)
            detail=request(session,'/products/'+str(created['id']))
            assert detail['status']=='PENDING' and not detail['reviews']
            row=dict(item,name=payload['name'],id=created['id'],image=photo,status='PENDING');result.append(row)
            journal=ROOT/'data/api-product-submission-progress.json';journal.parent.mkdir(exist_ok=True)
            journal.write_text(json.dumps(result,ensure_ascii=False,indent=2),encoding='utf-8')
        request(session,'/auth/logout',{},method='POST')
        if len(result)%10==0:print('Submitted pending products: '+str(len(result)),flush=True)
    with (ROOT/'docs/演示数据/商品清单.csv').open('w',encoding='utf-8-sig',newline='') as f:
        writer=csv.DictWriter(f,fieldnames=list(result[0]));writer.writeheader();writer.writerows(result)
    print('Submitted through upload and product APIs: '+str(len(result)),flush=True)
    return result

def backup_and_remove(listings):
    properties={}
    for line in (ROOT/'config/application-local.properties').read_text(encoding='utf-8-sig').splitlines():
        if '=' in line and not line.lstrip().startswith('#'):
            key,value=line.split('=',1);properties[key.strip()]=value.strip()
    password=properties.get('spring.datasource.password','').replace('\\','\\\\').replace('"','\\"')
    with tempfile.NamedTemporaryFile(mode='w',encoding='utf-8',suffix='.cnf',delete=False) as f:
        options=Path(f.name);f.write('[client]\nhost=localhost\nport=3306\nuser='+properties.get('spring.datasource.username','root')+'\npassword="'+password+'"\ndefault-character-set=utf8mb4\n')
    client=Path('D:/mysql-5.7.44-winx64/bin');backup=ROOT/'data/seed-backups'/dt.datetime.now().strftime('%Y%m%d-%H%M%S');backup.mkdir(parents=True)
    def run(sql):
        r=subprocess.run([str(client/'mysql.exe'),'--defaults-extra-file='+str(options),'--batch','--skip-column-names','agri_help'],input=sql.encode(),stdout=subprocess.PIPE,stderr=subprocess.PIPE,check=True)
        return r.stdout.decode('utf-8').strip()
    try:
        owners=','.join("'"+p+"'" for p in sorted({p['owner'] for p in listings}))
        target='SELECT p.id FROM products p JOIN users u ON p.owner_id=u.id WHERE u.username IN ('+owners+')'
        assert int(run('SELECT COUNT(*) FROM applications WHERE product_id IN ('+target+');'))==0,'Products have orders; do not replace'
        assert int(run('SELECT COUNT(*) FROM marketplace_messages WHERE product_id IN ('+target+');'))==0,'Products have messages; do not replace'
        with (backup/'agri_help-before-api-resubmit.sql').open('wb') as f:
            subprocess.run([str(client/'mysqldump.exe'),'--defaults-extra-file='+str(options),'--single-transaction','--databases','agri_help'],stdout=f,stderr=subprocess.PIPE,check=True)
        run("START TRANSACTION; CREATE TEMPORARY TABLE old_seed_products AS "+target+"; DELETE FROM marketplace_inbox WHERE kind='PRODUCT' AND target_id IN (SELECT id FROM old_seed_products); DELETE FROM reviews WHERE product_id IN (SELECT id FROM old_seed_products); DELETE FROM products WHERE id IN (SELECT id FROM old_seed_products); COMMIT;")
        print('Backup: '+str(backup),flush=True)
    finally:options.unlink(missing_ok=True)

if __name__=='__main__':
    parser=argparse.ArgumentParser();parser.add_argument('--replace-existing',action='store_true');args=parser.parse_args()
    accounts=list(csv.DictReader((ROOT/'docs/演示数据/账号清单.csv').open(encoding='utf-8-sig')))
    listings=list(csv.DictReader((ROOT/'docs/演示数据/商品清单.csv').open(encoding='utf-8-sig')))
    if not args.replace_existing:raise SystemExit('Use --replace-existing to back up and replace the current demo products.')
    backup_and_remove(listings)
    submit_products(accounts,listings)
