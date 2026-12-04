/** Normalize browser-supported logo formats to a bounded PNG that the PDF services can embed. */
export async function printableLogo(data:string):Promise<string>{
 const image=new Image();await new Promise<void>((resolve,reject)=>{image.onload=()=>image.naturalWidth&&image.naturalHeight?resolve():reject(Error("Imagen inválida."));image.onerror=()=>reject(Error("El archivo no contiene una imagen válida."));image.src=data;});
 const canvas=document.createElement("canvas");let scale=Math.min(1,1024/Math.max(image.naturalWidth,image.naturalHeight));
 for(let attempt=0;attempt<8;attempt++){
  canvas.width=Math.max(1,Math.round(image.naturalWidth*scale));canvas.height=Math.max(1,Math.round(image.naturalHeight*scale));const context=canvas.getContext("2d");if(!context)throw Error("No se pudo preparar el logo para impresión.");context.drawImage(image,0,0,canvas.width,canvas.height);const png=canvas.toDataURL("image/png");if(png.length<=1950000)return png;scale*=.75;
 }
 throw Error("El logo es demasiado grande. Selecciona una imagen más pequeña.");
}
