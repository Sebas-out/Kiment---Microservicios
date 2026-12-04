export type DatePreset = "today" | "yesterday" | "week" | "fortnight" | "month" | "custom";
export type DashboardFilters = { preset: DatePreset; from: string; to: string; branchId: string | null };
export type Breakdown = { label: string; value: number };
export type ProductSales = { id: string; name: string; variant?: string; quantity: number; amount: number };
export type CriticalStock = { id: string; name: string; variant?: string; sku?:string; branchId?:string; available: number; level: "out" | "low" };
export type DashboardData = {
 totals: { sales:number;month:number;previousMonth:number;count:number;cancelledCount:number;cancelledAmount:number;products:number;variants:number };
 sales:{date:string;amount:number}[];payments:Breakdown[];documents:Breakdown[];statuses:Breakdown[];products:ProductSales[];stock:CriticalStock[];
};
export type DashboardResult = { status:"ready";data:DashboardData;stockError?:string };
