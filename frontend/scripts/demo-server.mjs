// Explicit local demo only. No database access; no production service is contacted.
import {createServer} from 'node:http';
import {spawn} from 'node:child_process';
import {readFile} from 'node:fs/promises';
import {once} from 'node:events';
const uuid=n=>`10000000-0000-4000-8000-${String(n).padStart(12,'0')}`;
const actor=uuid(1), now=new Date().toISOString();
const permissions=['SALE_CREATE','QUOTATION_CREATE','REPORT_READ','CUSTOMER_READ','CUSTOMER_WRITE','PRODUCT_READ','PRODUCT_WRITE','CATEGORY_WRITE','VARIANT_WRITE','STOCK_READ','STOCK_ADJUST','MOVEMENT_READ','STOCK_REPORT_READ','BRANCH_READ','BRANCH_CREATE','BRANCH_UPDATE','BRANCH_DISABLE','USER_READ','USER_CREATE','USER_UPDATE','USER_ROLE_CHANGE','USER_DISABLE'];
const user={id:actor,firstName:'DEMO',lastName:'Administrador',email:'admin@demo.invalid',dni:'00000000',phone:null,role:'ADMIN',branchId:null,enabled:true,hasProfileImage:false,createdAt:now,updatedAt:now};
const branches=['Kiments (San Carlos)','Kiments (Gamarra)'].map((name,index)=>({id:uuid(10+index),name,code:'DEMO-0'+(index+1),branchType:'VENTA',city:'Lima',address:'Sucursal de demostración',phone:null,email:null,ubigeo:null,sunatCode:null,enabled:true,createdAt:now,updatedAt:now}));
const categories=['PANTALONES','PRENDAS ÚNICAS','CONJUNTO'].map((name,index)=>({id:uuid(20+index),name,description:'Catálogo de demostración',enabled:true}));
const colors=[['AZUL','#172e71'],['COCOA','#8f6251'],['BEIGE','#dfcba8'],['GUINDA','#913347']].map(([name,hex],index)=>({id:uuid(30+index),name,hex,enabled:true}));
const sizes=['XS','S','M','L'].map((name,index)=>({id:uuid(40+index),name,enabled:true,sortOrder:index}));
const names=['ZOE RAYAS','ZOE ENTERO','VALENTINA','ESPERANZA RAYAS','ESPERANZA ENTERO','JADE','CRISTELL RAYAS','CRISTELL ENTERO','SOPHIA','ISADORA','CHARLOTTE','VERÓNICA'];
const photos=new Map();
function barcode(n){const digits='200'+String(n).padStart(9,'0');const sum=[...digits].reduce((s,d,i)=>s+Number(d)*(i%2?3:1),0);return digits+((10-sum%10)%10);}
const products=names.map((name,index)=>{
 const id=uuid(100+index),category=categories[index%3];
 const variants=colors.flatMap((color,c)=>sizes.map((size,s)=>({id:uuid(1000+index*16+c*4+s),productId:id,productName:name,colorId:color.id,colorName:color.name,colorHex:color.hex,sizeId:size.id,sizeName:size.name,sku:`DEMO-${index+1}-${c+1}-${size.name}`,barcode:barcode(index*16+c*4+s+1),price:index%3===0?45:75,wholesalePrice:index%3===0?35:65,stockByBranch:Object.fromEntries(branches.map((branch,b)=>[branch.id,(index+c+s+b)%9+1])),totalStock:12,enabled:true})));
 const images=[null,...colors.map(color=>color.id)].map((colorId,c)=>{const imageId=uuid(5000+index*5+c);photos.set(imageId,`look-${index%3}-${Math.max(0,c-1)}.png`);return{id:imageId,productId:id,colorId,colorName:colors.find(color=>color.id===colorId)?.name??null,url:`/api/v1/products/${id}/images/${imageId}`,sortOrder:0,mimeType:'image/png'};});
 return{id,name,categoryId:category.id,categoryName:category.name,description:'Producto ficticio para visualizar el POS',enabled:true,autoSku:true,autoBarcode:true,variants,images};
});
const token={accessToken:'local-demo-admin',tokenType:'Bearer',expiresIn:3600,refreshToken:'d'.repeat(43)};
const server=createServer(async(req,res)=>{
 try{
 const url=new URL(req.url,'http://127.0.0.1');
 const send=(status,data)=>{res.writeHead(status,{'Content-Type':'application/json','Cache-Control':'no-store'});res.end(JSON.stringify(data));};
 const page=items=>{const n=Math.max(0,Number(url.searchParams.get('page')||0)),size=Math.max(1,Math.min(100,Number(url.searchParams.get('size')||20)));return{content:items.slice(n*size,(n+1)*size),page:n,size,totalElements:items.length,totalPages:Math.ceil(items.length/size)};};
 let raw='';for await(const chunk of req){raw+=chunk;if(raw.length>262144)return send(413,{detail:'Solicitud demasiado grande'});}let body={};try{body=raw?JSON.parse(raw):{};}catch{return send(400,{detail:'JSON inválido'});}
 if(url.pathname==='/api/v1/auth/login')return body.email==='admin@demo.invalid'&&body.password==='DemoKiments123!'?send(200,token):send(401,{detail:'Usa la cuenta de demostración'});
 if(url.pathname==='/api/v1/auth/refresh')return body.refreshToken===token.refreshToken?send(200,token):send(401,{detail:'Sesión demo inválida'});
 if(url.pathname==='/api/v1/auth/logout'){res.writeHead(204);return res.end();}
 if(req.headers.authorization!=='Bearer '+token.accessToken)return send(401,{detail:'Inicia sesión con la cuenta demo'});
 if(url.pathname==='/api/v1/auth/me')return send(200,{user,permissions});
 if(req.method!=='GET')return send(409,{detail:'Esta operación no está habilitada en el backend demo. No se modificaron datos reales.'});
 if(url.pathname==='/api/v1/branches')return send(200,page(branches));
 if(url.pathname==='/api/v1/users')return send(200,page([user]));
 if(url.pathname==='/api/v1/roles')return send(200,[{id:1,code:'ADMIN',name:'Administrador',description:'Modo demo'}]);
 if(url.pathname==='/api/v1/products')return send(200,page(products));
 if(url.pathname==='/api/v1/products/variants')return send(200,page(products.flatMap(p=>p.variants)));
 if(url.pathname==='/api/v1/products/barcode-data')return send(200,page(products.flatMap(p=>p.variants.map(v=>({...v,variantId:v.id})))));
 for(const [name,items]of Object.entries({categories,colors,sizes}))if(url.pathname==='/api/v1/'+name)return send(200,page(items));
 const photo=url.pathname.match(/^\/api\/v1\/products\/[^/]+\/images\/([^/]+)$/);
 if(photo&&photos.has(photo[1])){const bytes=await readFile(new URL('../public/demo/'+photos.get(photo[1]),import.meta.url));res.writeHead(200,{'Content-Type':'image/png','Cache-Control':'no-store'});return res.end(bytes);}
 if(url.pathname==='/api/v1/reports/inventory/summary'){const variants=products.flatMap(p=>p.variants);return send(200,{totalVariants:variants.length,variantsWithStock:variants.length,variantsOutOfStock:0,totalQuantity:variants.reduce((s,v)=>s+Object.values(v.stockByBranch).reduce((a,b)=>a+b,0),0)});}
 if(['/api/v1/stock-movements','/api/v1/stock-transfers'].includes(url.pathname))return send(200,page([]));
 return send(404,{detail:'Recurso no disponible en la demostración'});
 }catch{res.writeHead(500,{'Content-Type':'application/json'});res.end(JSON.stringify({detail:'No se pudo completar la operación demo'}));}
});
server.listen(8099,'127.0.0.1');await once(server,'listening');
const frontend=spawn(process.execPath,['node_modules/next/dist/bin/next','dev','--webpack','--hostname','127.0.0.1','--port','3010'],{cwd:process.cwd(),env:{...process.env,NODE_ENV:'development',KIMENTS_LOCAL_DEMO:'1',APP_ORIGIN:'http://127.0.0.1:3010',AUTH_API_URL:'http://127.0.0.1:8099',CATALOG_API_URL:'http://127.0.0.1:8099'},stdio:'inherit',windowsHide:true});
console.log('\nMODO DEMO LOCAL · http://127.0.0.1:3010/clientes\nCorreo: admin@demo.invalid\nContraseña: DemoKiments123!\nSin acceso a PostgreSQL ni servicios reales.\n');
function stop(){frontend.kill();server.close();}process.on('SIGINT',stop);process.on('SIGTERM',stop);frontend.on('exit',()=>{server.close();});
