export const brandingEvent="kiments:company-branding-updated";
export function brandingChanged(){if(typeof window!=="undefined")window.dispatchEvent(new Event(brandingEvent));}
