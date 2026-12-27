"""Verify demo accounts and the pending catalog without approving any products."""
from pathlib import Path
import json,csv,urllib.request,urllib.error,http.cookiejar,concurrent.futures
root=Path(__file__).resolve().parents[1];base='http://127.0.0.1:5173/api'
accounts=list(csv.DictReader((root/'docs/演示数据/账号清单.csv').open(encoding='utf-8-sig')))
listings=list(csv.DictReader((root/'docs/演示数据/商品清单.csv').open(encoding='utf-8-sig')))
def request(client,path,body=None):
 data=None if body is None else json.dumps(body).encode()
 with client.open(urllib.request.Request(base+path,data=data,headers={'Content-Type':'application/json'}),timeout=30) as r:
  data=r.read();return json.loads(data) if data else {}
def login(a):
 client=urllib.request.build_opener(urllib.request.HTTPCookieProcessor(http.cookiejar.CookieJar()))
 user=request(client,'/auth/login',{'username':a['username'],'password':a['password']})
 assert user['username']==a['username'] and user['role']==a['role']
 if a['role']=='FARMER':
  mine=request(client,'/products?scope=mine')
  assert mine['total']==2 and all(p['status']=='PENDING' for p in mine['items'])
 request(client,'/auth/logout',{})
 return True
with concurrent.futures.ThreadPoolExecutor(max_workers=4) as pool: results=list(pool.map(login,accounts))
assert len(results)==62
for username in ['farmer','buyer']:
 try:login({'username':username,'password':'Demo123456','role':'BUYER'});raise AssertionError('Old account still works')
 except urllib.error.HTTPError as e:assert e.code==401
session=urllib.request.build_opener(urllib.request.HTTPCookieProcessor(http.cookiejar.CookieJar()))
request(session,'/auth/login',{'username':'admin','password':'Demo123456'})
admin=request(session,'/products?scope=admin&status=PENDING');assert admin['total']==62
pending=[]
for page in range(1,8):pending+=request(session,'/products?scope=admin&status=PENDING&page='+str(page))['items']
assert len(pending)==62 and all('新鲜' not in p['name'] for p in pending)
for p in pending:
 detail=request(session,'/products/'+str(p['id']))
 assert detail['status']=='PENDING' and detail['reviews']==[]
images={p['image'] for p in pending};assert len(images)==62
for path in images:
 with urllib.request.urlopen('http://127.0.0.1:5173'+path,timeout=30) as r:
  assert r.headers.get('Content-Type','').startswith('image/') and r.read(3)==b'\xff\xd8\xff'
public=urllib.request.build_opener()
assert request(public,'/products')['total']==0
assert len({p['city_code'][:2] for p in request(public,'/market/distribution')})==31
notifications=request(session,'/inbox');assert notifications['unread']==62
request(session,'/auth/logout',{})
report={'accounts_login_passed':62,'old_accounts_rejected':True,'admin_login_preserved':True,'farmer_product_count':2,'pending_product_count':62,'public_product_count':0,'photos_uploaded_via_api':62,'province_coverage':31,'fresh_word_removed':True,'auto_approval_records':0,'admin_unread_review_notifications':62,'approval_performed':False}
(root/'docs/演示数据/验证结果.json').write_text(json.dumps(report,ensure_ascii=False,indent=2),encoding='utf-8')
print(json.dumps(report,ensure_ascii=True))
