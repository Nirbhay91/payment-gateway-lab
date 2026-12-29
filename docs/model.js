export const empty = () => ({payments:[],events:[],keys:{},eventIds:{}});
const uid = p => p+'_'+crypto.randomUUID().replaceAll('-','');
const assert = (test,message) => {if(!test)throw new Error(message);};
const now = () => new Date().toISOString();
const copy = x => structuredClone(x);
export function create(state, data, key) {
  const {amount,currency,provider}=data;
  const reference=String(data.reference||'').trim();
  assert(reference && reference.length<=100 && !reference.includes('|'),'Enter a valid order reference.');
  assert(Number.isInteger(amount)&&amount>=100&&amount<=100000000,'Enter an amount between 1 and 1,000,000.');
  assert(['INR','USD'].includes(currency)&&['STRIPE','RAZORPAY'].includes(provider),'Invalid currency or provider.');
  const k='create:'+key,hash=JSON.stringify([reference,amount,currency,provider]);
  if(state.keys[k]){assert(state.keys[k].hash===hash,'Idempotency key conflict.');return state.payments.find(p=>p.id===state.keys[k].id);}
  const p={id:uid('pay'),reference,amount,currency,provider,status:'PENDING',refunded:0,createdAt:now()};
  state.payments.unshift(p); state.keys[k]={hash,id:p.id};
  state.events.unshift({id:uid('evt'),type:'payment.created',paymentId:p.id,createdAt:now(),detail:'Mock payment intent created'});
  return copy(p);
}
export async function sign(secret,timestamp,raw) {
  const key=await crypto.subtle.importKey('raw',new TextEncoder().encode(secret),{name:'HMAC',hash:'SHA-256'},false,['sign']);
  const bytes=await crypto.subtle.sign('HMAC',key,new TextEncoder().encode(timestamp+'.'+raw));
  return Array.from(new Uint8Array(bytes),x=>x.toString(16).padStart(2,'0')).join('');
}
export async function verify(secret,timestamp,raw,signature,clock=Math.floor(Date.now()/1000)){
  if(Math.abs(timestamp-clock)>300||typeof signature!=='string'||!/^[a-f0-9]{64}$/i.test(signature))return false;
  const expected=await sign(secret,timestamp,raw);
  let difference=0; for(let i=0;i<expected.length;i++)difference|=expected.charCodeAt(i)^signature.toLowerCase().charCodeAt(i);
  return difference===0;
}
export async function webhook(state,secret,timestamp,raw,signature) {
  assert(await verify(secret,timestamp,raw,signature),'Invalid or expired webhook signature.');
  const item=JSON.parse(raw), p=state.payments.find(x=>x.id===item.paymentId);
  assert(p,'Payment not found.');
  const hash=JSON.stringify([item.paymentId,item.type]), eid='event:'+item.eventId;
  assert(typeof item.eventId==='string'&&item.eventId.length>0,'Missing event ID.');
  if(state.eventIds[eid]){assert(state.eventIds[eid]===hash,'Event ID conflict.');return copy(p);}
  assert(['payment.succeeded','payment.failed'].includes(item.type),'Unsupported event.');
  assert(p.status==='PENDING','Payment is no longer pending.');
  p.status=item.type==='payment.succeeded'?'SUCCEEDED':'FAILED';
  state.eventIds[eid]=hash; state.events.unshift({id:item.eventId,type:item.type,paymentId:p.id,createdAt:now(),detail:'Verified mock provider event'});
  return copy(p);
}
export async function simulate(state,secret,paymentId,outcome) {
  assert(['success','failure'].includes(outcome),'Invalid outcome.');
  const raw=JSON.stringify({eventId:uid('evt'),paymentId,type:outcome==='success'?'payment.succeeded':'payment.failed'});
  const ts=Math.floor(Date.now()/1000), sig=await sign(secret,ts,raw);
  const payment=await webhook(state,secret,ts,raw,sig);
  return {payment,ts,raw,sig};
}
export function refund(state,paymentId,amount,key){
  const p=state.payments.find(x=>x.id===paymentId);assert(p,'Payment not found.');
  const k='refund:'+key,hash=JSON.stringify([paymentId,amount]);
  if(state.keys[k]){assert(state.keys[k].hash===hash,'Idempotency key conflict.');return copy(p);}
  assert(['SUCCEEDED','PARTIALLY_REFUNDED'].includes(p.status),'Only successful payments can be refunded.');
  assert(Number.isInteger(amount)&&amount>0&&amount<=p.amount-p.refunded,'Refund must not exceed the remaining balance.');
  p.refunded+=amount;p.status=p.refunded===p.amount?'REFUNDED':'PARTIALLY_REFUNDED';state.keys[k]={hash,id:p.id};
  state.events.unshift({id:uid('evt'),type:'refund.succeeded',paymentId:p.id,createdAt:now(),detail:'Mock refund of '+amount+' minor units'});
  return copy(p);
}
