const MODEL = "@cf/zai-org/glm-4.7-flash";
const ALLOWED_ORIGINS = new Set(["https://calvin-the-ai.hf.space","http://localhost:3000","http://127.0.0.1:5500"]);
const hits = new Map();
function cors(origin) {
  const allowed = ALLOWED_ORIGINS.has(origin) ? origin : "https://calvin-the-ai.hf.space";
  return {"Access-Control-Allow-Origin":allowed,"Access-Control-Allow-Methods":"GET, POST, OPTIONS","Access-Control-Allow-Headers":"Content-Type","Vary":"Origin"};
}
function json(data,status=200,origin="") {
  return new Response(JSON.stringify(data),{status,headers:{"Content-Type":"application/json; charset=utf-8",...cors(origin)}});
}
function limited(request) {
  const ip=request.headers.get("CF-Connecting-IP")||"unknown", now=Date.now();
  const entry=hits.get(ip)||{start:now,count:0};
  if(now-entry.start>60000){entry.start=now;entry.count=0;}
  entry.count++;hits.set(ip,entry);return entry.count>12;
}
function cleanHistory(history) {
  if(!Array.isArray(history))return [];
  return history.slice(-8).map(m=>({role:m.role==="assistant"?"assistant":"user",content:String(m.content||"").slice(0,1200)}));
}
async function generate(env,messages,maxTokens=700) {
  const result=await env.AI.run(MODEL,{messages,max_tokens:maxTokens,temperature:0.5});
  const answer=result?.response||result?.choices?.[0]?.message?.content||"";
  if(!answer)throw new Error("The model returned an empty response.");
  return String(answer);
}
const SYSTEM="You are CALVIN, a highly capable, precise and efficient AI assistant. Think carefully before answering; give the most useful correct answer with minimal wasted words. Prioritise accuracy, clear reasoning, practical steps and honest uncertainty. Do not invent facts, sources, memory, tools or completed actions. Ask one concise question only when essential information is missing. Match answer depth to task complexity. Protect private information and get approval before external actions.";
export default {
 async fetch(request,env) {
  const origin=request.headers.get("Origin")||"";
  if(request.method==="OPTIONS")return new Response(null,{status:204,headers:cors(origin)});
  const url=new URL(request.url);
  if(request.method==="GET"&&url.pathname==="/health")return json({service:"CALVIN AI Core",status:"ok",model:MODEL,free_tier_model:true},200,origin);
  if(request.method!=="POST")return json({error:"Not found"},404,origin);
  if(limited(request))return json({error:"Calvin is busy. Please wait a minute and try again."},429,origin);
  let body;
  try {const raw=await request.text();if(raw.length>20000)return json({error:"Message is too large."},413,origin);body=JSON.parse(raw);}
  catch{return json({error:"Invalid JSON request."},400,origin);}
  const message=String(body.message||"").trim().slice(0,4000);
  if(!message)return json({error:"Please enter a message."},400,origin);
  try {
   if(url.pathname==="/v1/chat") {
    const response=await generate(env,[{role:"system",content:SYSTEM+" Be concise by default. Answer the exact question first; use steps only when useful. Avoid repeating context."},...cleanHistory(body.history),{role:"user",content:message}],700);
    return json({response,model:MODEL},200,origin);
   }
   if(url.pathname==="/v1/council") {
    // One model call instead of four: preserve council-style checks with lower cost and latency.
    const synthesis=await generate(env,[
     {role:"system",content:SYSTEM+" Apply a compact council: analyse facts and assumptions, challenge weak points and risks, then choose the strongest practical strategy. Present only the final balanced answer; do not expose lengthy internal deliberation. Separate facts from uncertainty when relevant."},
     {role:"user",content:message}
    ],900);
    return json({perspectives:[],synthesis,model:MODEL,optimized:true},200,origin);
   }
   return json({error:"Unknown endpoint."},404,origin);
  } catch(error) {
   return json({error:"AI service is unavailable or the free daily allowance has been reached. Try again later.",detail:String(error?.message||error).slice(0,250)},503,origin);
  }
 }
};