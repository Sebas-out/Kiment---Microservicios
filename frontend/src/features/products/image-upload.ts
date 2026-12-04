const inputLimit=20*1024*1024;
const uploadLimit=5*1024*1024;
/** Decode locally and send a bounded PNG/JPEG, including when the source is WebP. */
export async function prepareProductImage(file:File):Promise<string>{
 if(!["image/jpeg","image/png","image/webp"].includes(file.type)||!file.size||file.size>inputLimit)throw Error("Selecciona un JPG, PNG o WebP de hasta 20 MB.");
 let bitmap:ImageBitmap;
 try{bitmap=await createImageBitmap(file);}catch{throw Error("No se pudo abrir esta imagen. Prueba con otro JPG o PNG.");}
 try{
  if(!bitmap.width||!bitmap.height||bitmap.width*bitmap.height>40000000)throw Error("La imagen es demasiado grande. Usa una foto de hasta 40 megapíxeles.");
  const scale=Math.min(1,1600/Math.max(bitmap.width,bitmap.height));
  const canvas=document.createElement("canvas");canvas.width=Math.max(1,Math.round(bitmap.width*scale));canvas.height=Math.max(1,Math.round(bitmap.height*scale));
  const context=canvas.getContext("2d");if(!context)throw Error("El navegador no pudo preparar la imagen.");
  const png=file.type==="image/png";
  if(!png){context.fillStyle="#ffffff";context.fillRect(0,0,canvas.width,canvas.height);}
  context.drawImage(bitmap,0,0,canvas.width,canvas.height);
  const blob=await new Promise<Blob>((resolve,reject)=>canvas.toBlob(result=>result?resolve(result):reject(Error("No se pudo preparar la imagen.")),png?"image/png":"image/jpeg",0.86));
  if(blob.size>uploadLimit)throw Error("La imagen preparada supera 5 MB. Prueba con una foto más pequeña.");
  return await new Promise<string>((resolve,reject)=>{const reader=new FileReader();reader.onload=()=>resolve(String(reader.result));reader.onerror=()=>reject(Error("No se pudo leer la imagen."));reader.readAsDataURL(blob);});
 }finally{bitmap.close();}
}
/** Convert only locally prepared images; never fetch an arbitrary URL. */
export function productImageBlob(value:string):Blob{
 const match=/^data:(image\/(?:png|jpeg));base64,([A-Za-z0-9+/]+={0,2})$/.exec(value);
 if(!match)throw Error("La imagen no está preparada. Vuelve a seleccionarla.");
 const decoded=atob(match[2]);if(!decoded.length||decoded.length>uploadLimit)throw Error("La imagen supera el tamaño permitido.");
 const bytes=Uint8Array.from(decoded,c=>c.charCodeAt(0));return new Blob([bytes],{type:match[1]});
}
