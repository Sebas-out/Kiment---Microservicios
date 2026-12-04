"use client";
import {useLayoutEffect,useRef,useState,type ReactNode} from "react";
import {createPortal} from "react-dom";
export function HistoryMenu({anchor,title,onClose,children}:{anchor:HTMLElement;title:string;onClose:()=>void;children:ReactNode}){
 const ref=useRef<HTMLDivElement>(null);const [position,setPosition]=useState<{left:number;top:number}>();
 useLayoutEffect(()=>{
  const menu=ref.current;if(!menu)return;
  const locks:{node:HTMLElement;overflow:string;overscroll:string}[]=[];
  const locked=new Set<HTMLElement>();
  const lock=(node:HTMLElement)=>{if(locked.has(node))return;locked.add(node);locks.push({node,overflow:node.style.overflow,overscroll:node.style.overscrollBehavior});node.style.overflow="hidden";node.style.overscrollBehavior="none";};
  const bodyPadding=document.body.style.paddingRight;const scrollbar=window.innerWidth-document.documentElement.clientWidth;
  if(scrollbar>0)document.body.style.paddingRight=(parseFloat(getComputedStyle(document.body).paddingRight)+scrollbar)+"px";
  lock(document.documentElement);lock(document.body);
  for(let parent=anchor.parentElement;parent&&parent!==document.body;parent=parent.parentElement){const style=getComputedStyle(parent);if(/auto|scroll/.test(style.overflow+style.overflowY+style.overflowX))lock(parent);}
  const box=anchor.getBoundingClientRect(),width=menu.offsetWidth,height=menu.offsetHeight;
  setPosition({left:Math.max(12,Math.min(box.right-width,window.innerWidth-width-12)),top:box.bottom+height+8<window.innerHeight?box.bottom+6:Math.max(12,box.top-height-6)});
  const keyboard=anchor.matches(":focus-visible");
  (keyboard?menu.querySelector<HTMLElement>("button:not(:disabled),a"):menu)?.focus({preventScroll:true});
  const outside=(event:PointerEvent)=>{if(!menu.contains(event.target as Node)&&!anchor.contains(event.target as Node))onClose();};
  const blockBackground=(event:Event)=>{if(!menu.contains(event.target as Node))event.preventDefault();};
  const keydown=(event:KeyboardEvent)=>{
   if(event.key==="Escape"){event.preventDefault();onClose();anchor.focus({preventScroll:true});return;}
   const items=[...menu.querySelectorAll<HTMLElement>("button:not(:disabled),a")];
   if(event.key==="Tab"){const index=items.indexOf(document.activeElement as HTMLElement);if(event.shiftKey&&(index<=0)){event.preventDefault();items.at(-1)?.focus({preventScroll:true});}else if(!event.shiftKey&&(index===-1||index===items.length-1)){event.preventDefault();items[0]?.focus({preventScroll:true});}}
   if(["ArrowDown","ArrowUp","Home","End"].includes(event.key)){event.preventDefault();const index=items.indexOf(document.activeElement as HTMLElement);const next=event.key==="Home"?0:event.key==="End"?items.length-1:event.key==="ArrowDown"?(index+1)%items.length:(index-1+items.length)%items.length;items[next]?.focus({preventScroll:true});}
   if(document.activeElement===menu&&[" ","PageDown","PageUp"].includes(event.key))event.preventDefault();
  };
  document.addEventListener("pointerdown",outside);document.addEventListener("keydown",keydown);document.addEventListener("wheel",blockBackground,{passive:false});document.addEventListener("touchmove",blockBackground,{passive:false});window.addEventListener("resize",onClose);
  return()=>{for(const saved of locks){saved.node.style.overflow=saved.overflow;saved.node.style.overscrollBehavior=saved.overscroll;}document.body.style.paddingRight=bodyPadding;document.removeEventListener("pointerdown",outside);document.removeEventListener("keydown",keydown);document.removeEventListener("wheel",blockBackground);document.removeEventListener("touchmove",blockBackground);window.removeEventListener("resize",onClose);};
 },[anchor,onClose]);
 return createPortal(<div ref={ref} tabIndex={-1} role="group" aria-label="Acciones del comprobante" className="ms-history-menu" style={{position:"fixed",left:position?.left??0,top:position?.top??0,visibility:position?"visible":"hidden"}}><header>{title}</header>{children}</div>,document.body);
}
