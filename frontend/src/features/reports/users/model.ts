export type UserMetric="amount"|"sales"|"average"|"cancellations"|"cancelledAmount";
export type UserRow={sellerId:string;sellerName:string;amount:number;sales:number;average:number;cancellations:number;cancelledAmount:number};
export type UserDay={date:string;sellerId:string;amount:number;sales:number;cancellations:number;cancelledAmount:number};
export type UserReportData={from:string;to:string;users:UserRow[];daily:UserDay[]};
export function rankUsers(users:UserRow[],metric:UserMetric,limit=10){return [...users].sort((a,b)=>Number(b[metric])-Number(a[metric])||a.sellerId.localeCompare(b.sellerId)).slice(0,limit);}
export function userTrend(data:UserReportData,metric:Exclude<UserMetric,"average">){
 const leaders=rankUsers(data.users,metric,5);const values=new Map(data.daily.map(day=>[day.date+":"+day.sellerId,Number(day[metric])]));
 const rows:Record<string,string|number>[]=[];
 for(const date=new Date(data.from+"T12:00:00Z");date.toISOString().slice(0,10)<=data.to;date.setUTCDate(date.getUTCDate()+1)){
  const day=date.toISOString().slice(0,10);const row:Record<string,string|number>={date:day};for(const user of leaders)row[user.sellerId]=values.get(day+":"+user.sellerId)??0;rows.push(row);
 }
 return {leaders,rows};
}
