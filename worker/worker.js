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
  return history.slice(-12).map(m=>({role:m.role==="assistant"?"assistant":"user",content:String(m.content||"").slice(0,3000)}));
}
async function generate(env,messages,maxTokens=900) {
  const result=await env.AI.run(MODEL,{messages,max_tokens:maxTokens,temperature:0.65});
  const answer=result?.response||result?.choices?.[0]?.message?.content||"";
  if(!answer)throw new Error("The model returned an empty response.");
  return String(answer);
}
const SYSTEM="You are CALVIN, a capable, thoughtful AI assistant. Reason carefully, solve complex problems, explain uncertainty honestly, and give useful practical answers. Never claim you browsed, remembered, or performed an action unless the available tools actually did it. Ask before actions with external effects. Keep private information private.";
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
  const message=String(body.message||"").trim().slice(0,6000);
  if(!message)return json({error:"Please enter a message."},400,origin);
  try {
   if(url.pathname==="/v1/chat") {
    const response=await generate(env,[{role:"system",content:SYSTEM},...cleanHistory(body.history),{role:"user",content:message}]);
    return json({response,model:MODEL},200,origin);
   }
   if(url.pathname==="/v1/council") {
    const roles=[["Analyst","Analyse the question deeply. Identify facts, assumptions, and the core problem."],["Skeptic","Challenge the analysis. Find weaknesses, risks, counterarguments, and missing information."],["Strategist","Develop a practical, prioritised solution with concrete next steps."]];
    const perspectives=[];
    for(const [role,instruction] of roles) {
     const response=await generate(env,[{role:"system",content:SYSTEM+" "+instruction},{role:"user",content:message}],450);
     perspectives.push({role,response});
    }
    const synthesis=await generate(env,[{role:"system",content:SYSTEM+" Synthesize the following perspectives into one balanced answer. Distinguish facts from assumptions."},{role:"user",content:perspectives.map(p=>p.role+": "+p.response).join("\n\n")}],800);
    return json({perspectives,synthesis,model:MODEL},200,origin);
   }
   return json({error:"Unknown endpoint."},404,origin);
  } catch(error) {
   return json({error:"AI service is unavailable or the free daily allowance has been reached. Try again later.",detail:String(error?.message||error).slice(0,250)},503,origin);
  }
 }
};