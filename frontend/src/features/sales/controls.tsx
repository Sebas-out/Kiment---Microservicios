"use client";
import { useEffect, useRef, useState, type ReactNode, type FormEvent } from "react";
import { Check, ChevronDown, Plus, Search, X, Zap } from "lucide-react";
import type {CustomerProblem} from "@/features/ms03/contracts";
import { normalize, type Customer } from "./model";

export function Modal({ title, children, onClose, wide = false, className = "" }: { className?: string; title: string; children: ReactNode; onClose: () => void; wide?: boolean }) {
  const ref = useRef<HTMLDialogElement>(null);
  useEffect(() => { const node = ref.current!; const before = document.activeElement; node.showModal(); return () => { node.close(); if (before instanceof HTMLElement && before.isConnected) before.focus(); }; }, []);
  return <dialog ref={ref} className={"sp-modal" + (wide ? " sp-modal-wide" : "") + " " + className} aria-label={title} onCancel={event => { event.preventDefault(); onClose(); }}><button type="button" className="sp-close" aria-label="Cerrar" onClick={onClose}><X size={18}/></button>{children}</dialog>;
}

type Option = { id: string; label: string; detail?: string; icon?: ReactNode };
export function Picker({ label, value, options, placeholder, disabled, children, onChange,onSearch,showSelectedDetail=true }: { showSelectedDetail?:boolean;onSearch?:(query:string)=>void;label: string; value: string; options: Option[]; placeholder?: string; disabled?: boolean; children?: ReactNode; onChange: (value: string) => void }) {
  const [open, setOpen] = useState(false);
  const [query, setQuery] = useState("");
  const ref = useRef<HTMLDivElement>(null);
  const search = useRef<HTMLInputElement>(null);
  const trigger = useRef<HTMLButtonElement>(null);
  const selected = options.find(option => option.id === value);
  useEffect(() => {
    if (!open) return;
    search.current?.focus();
    function outside(event: PointerEvent) { if (!ref.current?.contains(event.target as Node)) setOpen(false); }
    function escape(event: KeyboardEvent) { if (event.key === "Escape") { event.preventDefault(); setOpen(false); trigger.current?.focus(); } }
    document.addEventListener("pointerdown", outside); document.addEventListener("keydown", escape);
    return () => { document.removeEventListener("pointerdown", outside); document.removeEventListener("keydown", escape); };
  }, [open]);
  return <div className="sp-picker" ref={ref}>
    <button type="button" ref={trigger} aria-label={label} aria-expanded={open} disabled={disabled} onClick={() => { setQuery("");if(!open)onSearch?.(""); setOpen(!open); }}>{selected?.icon}<span><strong>{selected?.label || placeholder || "Selecciona"}</strong>{showSelectedDetail && selected?.detail && <small>{selected.detail}</small>}</span><ChevronDown size={13}/></button>
    {open && <div className="sp-picker-menu" role="group" aria-label={"Opciones de " + label}><div className="sp-picker-search"><Search size={14}/><input ref={search} aria-label={"Buscar " + label.toLowerCase()} placeholder={"Buscar " + label.toLowerCase() + "..."} value={query} onChange={event => {setQuery(event.target.value);onSearch?.(event.target.value);}} /></div>
      {children && <div onClick={() => setOpen(false)}>{children}</div>}
      <div className="sp-picker-options">{options.filter(option => !!onSearch||normalize(option.label + " " + (option.detail ?? "")).includes(normalize(query))).map(option => <button type="button" key={option.id} aria-pressed={value === option.id} onClick={() => { onChange(option.id); setOpen(false); trigger.current?.focus(); }}>{option.icon}<span><strong>{option.label}</strong>{option.detail && <small>{option.detail}</small>}</span>{value === option.id && <Check size={14}/>}</button>)}{!options.some(option => !!onSearch||normalize(option.label + " " + (option.detail ?? "")).includes(normalize(query))) && <p>Sin resultados</p>}</div>
    </div>}
  </div>;
}

export function ClientActions({ onCreate }: { onCreate: (quick: boolean) => void }) {
  return <div className="sp-client-actions"><button type="button" onClick={() => onCreate(false)}><Plus size={17}/><span>Nuevo cliente</span></button><button type="button" onClick={() => onCreate(true)}><Zap size={17}/><span>Crear cliente rápido<small>Solo con número de celular</small></span></button></div>;
}

export function CustomerForm({ quick, initial, onClose, onSave, onSelectExisting }: { onSelectExisting?:(id:string)=>Promise<void>;initial?: Customer; quick: boolean; onClose: () => void; onSave: (customer: Customer) => string | void | Promise<string|void> }) {
  const [conflict,setConflict]=useState<CustomerProblem>();
  const [selectedConflictId,setSelectedConflictId]=useState("");
  const [name, setName] = useState(initial?.name ?? "");
  const [documentType, setDocumentType] = useState<Customer["documentType"]>(initial?.documentType ?? "DNI");
  const [document, setDocument] = useState(initial?.document ?? "");
  const [phone, setPhone] = useState(initial?.phone ?? "");
  const [email, setEmail] = useState(initial?.email ?? "");
  const [address, setAddress] = useState(initial?.address ?? "");
  const [enabled, setEnabled] = useState(initial?.enabled ?? true);
  const [error, setError] = useState("");
  const validDocument = documentType === "DNI" ? /^\d{8}$/.test(document) : documentType === "RUC" ? /^\d{11}$/.test(document) : documentType === "SIN_DOCUMENTO" ? !document : /^[A-Za-z0-9]{6,12}$/.test(document);
  const [touched,setTouched]=useState<Record<string,boolean>>({});
  const touch=(field:string)=>setTouched(previous=>({...previous,[field]:true}));
  const addressRequired=!quick&&documentType==="RUC"&&!document.startsWith("10");
  const documentWarning=!quick&&touched.document&&!validDocument?(documentType==="DNI"?"El DNI debe contener 8 dígitos.":documentType==="RUC"?"El RUC debe contener 11 dígitos.":"Revisa el número de documento."):"";
  const phoneWarning=(touched.phone||quick)&&!!phone&&!/^\d{9}$/.test(phone)?"El celular debe contener 9 dígitos.":"";
  const addressWarning=addressRequired&&!address.trim()&&(!!document||touched.address)?"La dirección es obligatoria para RUC que no empiezan con 10.":"";
  const canSave=quick?/^\d{9}$/.test(phone):!!name.trim()&&validDocument&&(!phone||/^\d{9}$/.test(phone))&&(!addressRequired||!!address.trim());
  const [busy,setBusy]=useState(false);
  async function save(event: FormEvent) {
    event.preventDefault();
    if (phone && !/^\d{9}$/.test(phone)) { setError("Ingresa un celular de 9 dígitos."); return; }
    if (quick && !phone) { setError("Ingresa el número de celular."); return; }
    if (!quick && (!name.trim() || !validDocument)) { setError("Completa el nombre y un documento válido."); return; }
    if(addressRequired&&!address.trim()){setError("La dirección es obligatoria para RUC que no empiezan con 10.");return;}
    if(busy)return;setError("");setConflict(undefined);setSelectedConflictId("");setBusy(true);try{const failure = await onSave({ id: initial?.id ?? crypto.randomUUID(), enabled, name: quick ? "CLIENTE " + phone : name.trim(), documentType: quick ? "SIN_DOCUMENTO" : documentType, document: quick ? "" : document, phone, email: email.trim(), address: address.trim() });
    if (failure) setError(failure); }catch(failure){setError(failure instanceof Error?failure.message:"No se pudo guardar el cliente.");if(quick&&failure&&typeof failure==="object"&&"details" in failure){const details=failure.details as CustomerProblem;if(details?.candidates?.length||details?.existingCustomer)setConflict(details);}}finally{setBusy(false);}
  }
  return <Modal title={initial ? "Editar Cliente" : quick ? "Crear cliente rápido" : "Nuevo Cliente"} className={initial ? "cc-edit-modal" : ""} onClose={onClose}><form className="sp-client-form" onSubmit={save}><h2>{initial ? "Editar Cliente" : quick ? "Crear cliente rápido" : "Nuevo Cliente"}</h2><p>{initial ? "Modifica los datos del cliente seleccionado." : "Completa los datos para registrar un nuevo cliente."}</p>
    {!quick && <><label>Nombre completo / razón social<input autoFocus required maxLength={160} placeholder="María García López" value={name} onChange={event => setName(event.target.value)}/></label><div className="sp-document-fields"><label>Tipo Doc.<select value={documentType} onChange={event => { setDocumentType(event.target.value as Customer["documentType"]); setDocument("");setError("");setTouched(previous=>({...previous,document:false,address:false})); }}><option value="SIN_DOCUMENTO">Sin documento</option><option>DNI</option><option>RUC</option><option value="CE">Carné de Extranjería</option>{initial?.documentType==="PASAPORTE"&&<option value="PASAPORTE">Pasaporte (registrado)</option>}</select></label><label>Nro. Documento<input disabled={documentType === "SIN_DOCUMENTO"} required={documentType !== "SIN_DOCUMENTO"} inputMode={["DNI", "RUC"].includes(documentType) ? "numeric" : "text"} maxLength={documentType === "DNI" ? 8 : documentType === "RUC" ? 11 : 12} placeholder={documentType==="RUC"?"20123456789":documentType==="SIN_DOCUMENTO"?"No corresponde":"12345678"} aria-invalid={!!documentWarning} aria-describedby={documentWarning?"customer-document-warning":undefined} onBlur={()=>touch("document")} value={document} onChange={event => setDocument(["DNI","RUC"].includes(documentType)?event.target.value.replace(/\D/g, ""):event.target.value.trim())}/></label><button type="button" className="sp-document-search" title="Consulta de documentos pendiente de conectar" onClick={() => setError("La búsqueda automática de documentos aún no está disponible. Completa los datos manualmente.")}><Search size={14}/>Buscar</button></div>{documentWarning&&<small id="customer-document-warning" className="sp-field-warning" role="status">{documentWarning}</small>}</>}
    <div className="sp-two"><label>Teléfono<input autoFocus={quick} required={quick} type="tel" onBlur={()=>touch("phone")} aria-invalid={!!phoneWarning} aria-describedby={phoneWarning?"customer-phone-warning":undefined} maxLength={9} placeholder="987654321" value={phone} onChange={event => {setPhone(event.target.value.replace(/\D/g, ""));setConflict(undefined);setSelectedConflictId("");setError("");}}/></label>{!quick && <label>Correo (opcional)<input type="email" maxLength={254} placeholder="cliente@email.com" value={email} onChange={event => setEmail(event.target.value)}/></label>}</div>
    {phoneWarning&&<small id="customer-phone-warning" className="sp-field-warning" role="status">{phoneWarning}</small>}
    {!quick && <label>Dirección {addressRequired ? "(obligatoria)" : "(opcional)"}<textarea required={addressRequired} onBlur={()=>touch("address")} aria-invalid={!!addressWarning} aria-describedby={addressWarning?"customer-address-warning":undefined} rows={2} maxLength={250} placeholder="Av. Principal 123, Lima" value={address} onChange={event => setAddress(event.target.value)}/></label>}
    {addressWarning&&<small id="customer-address-warning" className="sp-field-warning" role="status">{addressWarning}</small>}
    {initial && <label>Estado<span className="cc-status-control"><span data-active={enabled}>{enabled ? "Activo" : "Inactivo"}</span><input type="checkbox" role="switch" aria-label="Cliente activo" checked={enabled} onChange={event => setEnabled(event.target.checked)}/></span></label>}{error && <p role="alert" className="sp-alert">{error}</p>}{quick&&conflict?.candidates?.length&&onSelectExisting?<label>Selecciona el cliente existente<Picker label="Cliente existente" value={selectedConflictId} options={conflict.candidates.filter(candidate=>candidate.enabled&&!candidate.isGeneric).map(candidate=>({id:candidate.id,label:candidate.name,detail:(candidate.documentNumber?candidate.documentType+" "+candidate.documentNumber:"Sin documento")+" · "+(candidate.phone||"")+" · "+new Date(candidate.createdAt).toLocaleDateString("es-PE")+" · "+candidate.id.slice(0,8)}))} onChange={setSelectedConflictId}/></label>:null}<footer><button type="button" onClick={onClose}>Cancelar</button>{quick&&conflict?.candidates?.length&&onSelectExisting?<button type="button" className="sp-primary" disabled={busy||!selectedConflictId} onClick={async()=>{if(!selectedConflictId||busy)return;setBusy(true);try{await onSelectExisting(selectedConflictId);}catch(failure){setError((failure as Error).message);}finally{setBusy(false);}}}>{busy?"Seleccionando...":"Usar cliente"}</button>:<button type="submit" disabled={busy||!canSave||!!conflict} className="sp-primary">{busy?"Guardando...":initial ? "Guardar cambios" : "Guardar"}</button>}</footer>
  </form></Modal>;
}
