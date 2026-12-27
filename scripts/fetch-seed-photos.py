import urllib.request,urllib.parse,hashlib,json,pathlib,concurrent.futures
root=pathlib.Path(__file__).resolve().parents[1]
assets=[('apple','Apple fruit.jpg'),('orange','Portocale.jpg'),('tomato','Tomatoes-2025.jpg'),('potato','Potato1.jpg'),('corn','Corn grains.JPG'),('eggs','Ten chicken eggs.jpg'),('honey','Big Honey Jar.jpg')]
def fetch(item):
 key,title=item;name=title.replace(' ','_');h=hashlib.md5(name.encode()).hexdigest()
 original='https://upload.wikimedia.org/wikipedia/commons/'+h[0]+'/'+h[:2]+'/'+urllib.parse.quote(name)
 url=original if key=='tomato' else 'https://upload.wikimedia.org/wikipedia/commons/thumb/'+h[0]+'/'+h[:2]+'/'+urllib.parse.quote(name)+'/1280px-'+urllib.parse.quote(name)
 dest=root/'scripts'/'seed-assets'/(key+'.jpg')
 if dest.exists() and dest.stat().st_size < 3*1024*1024:return key,str(dest.stat().st_size)
 req=urllib.request.Request(url,headers={'User-Agent':'AgriHelpDemo/1.0 (educational product catalog)'})
 with urllib.request.urlopen(req,timeout=35) as res:
  data=res.read()
  if not res.headers.get('Content-Type','').startswith('image/'):raise ValueError('Not an image')
  dest.write_bytes(data)
 return key,len(data)
with concurrent.futures.ThreadPoolExecutor(max_workers=1) as pool:
 for future in [pool.submit(fetch,item) for item in assets]:
  try:print(future.result())
  except Exception as e: print(type(e).__name__,str(e))
