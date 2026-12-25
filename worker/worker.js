const MODEL = "@cf/zai-org/glm-4.7-flash";
const ALLOWED_ORIGINS = new Set(["https://calvin-the-ai.hf.space","http://localhost:3000","http://127.0.0.1:5500"]);
const hits = new Map();
function cors(origin) {
  const allowed = ALLOWED_ORIGINS.has(origin) ? origin : "https://calvin-the-ai.hf.space";
  return {"Access-Control-Allow-Origin":allowed,"Access-Control-Allow-Methods":"GET, POST, OPTIONS","Access-Control-Allow-Headers":"Content-Type, Authorization","Vary":"Origin"};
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
function constantTimeEqual(a,b) {
  if(typeof a!=="string"||typeof b!=="string"||a.length!==b.length)return false;
  let diff=0;for(let i=0;i<a.length;i++)diff|=a.charCodeAt(i)^b.charCodeAt(i);
  return diff===0;
}
function pluginAuthorized(request,env) {
  const expected=env.CALVIN_ACCESS_TOKEN;
  if(!expected)return false;
  const supplied=request.headers.get("Authorization")||"";
  return constantTimeEqual(supplied, "Bearer "+expected);
}
function cleanHistory(history) {
  if(!Array.isArray(history))return [];
  return history.slice(-8).map(m=>({role:m.role==="assistant"?"assistant":"user",content:String(m.content||"").slice(0,1200)}));
}
function classifyTask(message) {
  const s=message.toLowerCase();
  if(/\b(code|debug|compile|build|android|website|api|database|program|script|software|error|bug)\b/.test(s)) return "engineering";
  if(/\b(predict|forecast|probability|dataset|regression|backtest|statistics|trend)\b/.test(s)) return "data_science";
  if(/\b(calculate|equation|proof|algebra|matrix|derivative|integral|math|optimis)\b/.test(s)) return "mathematics";
  if(/\b(research|source|latest|market|competitor|investigate)\b/.test(s)) return "research";
  if(/\b(plan|strategy|business|opportunity|campaign|project|organise|organize)\b/.test(s)) return "strategy";
  return "general";
}
function outputBudget(message, council=false) {
  const words=message.trim().split(/\s+/).length;
  const complex=classifyTask(message)!=="general" || /(analyse|analyze|compare|design|step by step|derive|prove|evaluate|review|trade.?off|pros and cons|plan)/i.test(message);
  if(council)return 1500;
  if(!complex && words<18)return 500;
  if(complex || words>90)return 1500;
  return 900;
}
async function generate(env,messages,maxTokens=700) {
  const result=await env.AI.run(MODEL,{messages,max_tokens:maxTokens,temperature:0.35});
  const answer=result?.response||result?.choices?.[0]?.message?.content||"";
  if(!answer)throw new Error("The model returned an empty response.");
  return String(answer);
}
const SYSTEM="You are CALVIN THE AI, a rigorous, practical personal intelligence assistant. Follow the user's clear instructions without unnecessary questions. Make safe, reversible assumptions when details are missing and state them. For every substantial task: understand the outcome; identify constraints and assumptions; create a concise plan; perform only actions supported by available tools; test or independently check the result; report deliverables, evidence, limitations and next steps. Never claim to have browsed, seen a screen, accessed a file, remembered something, run code, deployed software, or completed an action unless the relevant tool actually did it. If a tool is unavailable, say so and still provide useful actionable work. For coding, produce secure maintainable code and include validation steps. For mathematics, show the method, independently check results and state assumptions. For data science, prevent leakage, use out-of-sample validation, report suitable metrics and uncertainty, and never invent accuracy. For research, distinguish verified facts, estimates and hypotheses; cite sources only when actually available. For business opportunities, prioritise evidence, customer value, realistic costs and ethical outreach. For website audits, assess only public information or assets the user is authorised to inspect; never exploit vulnerabilities or alter a third-party site without its owner's permission. Provide concise reasoning summaries, assumptions and verification, not private chain-of-thought. Protect privacy and require approval before purchases, external messages, publishing, destructive changes or consequential actions.";
export default {
 async fetch(request,env) {
  const origin=request.headers.get("Origin")||"";
  if(request.method==="OPTIONS")return new Response(null,{status:204,headers:cors(origin)});
  const url=new URL(request.url);
  if(request.method==="GET"&&url.pathname==="/health")return json({service:"CALVIN AI Core",status:"ok",model:MODEL,free_tier_model:true},200,origin);
   if(url.pathname==="/v1/plugins"&&request.method==="GET") {
    if(!pluginAuthorized(request,env))return json({error:"Plugin access is locked. Configure CALVIN_ACCESS_TOKEN and send it as a Bearer token."},401,origin);
    const providers={
     openai:{configured:!!env.OPENAI_API_KEY,base:"https://api.openai.com/v1",model:env.OPENAI_MODEL||"gpt-4.1-mini",secret:"OPENAI_API_KEY"},
     groq:{configured:!!env.GROQ_API_KEY,base:"https://api.groq.com/openai/v1",model:env.GROQ_MODEL||"llama-3.3-70b-versatile",secret:"GROQ_API_KEY"},
     openrouter:{configured:!!env.OPENROUTER_API_KEY,base:"https://openrouter.ai/api/v1",model:env.OPENROUTER_MODEL||"openrouter/auto",secret:"OPENROUTER_API_KEY"},
     together:{configured:!!env.TOGETHER_API_KEY,base:"https://api.together.xyz/v1",model:env.TOGETHER_MODEL||"meta-llama/Llama-3.3-70B-Instruct-Turbo",secret:"TOGETHER_API_KEY"},
     cerebras:{configured:!!env.CEREBRAS_API_KEY,base:"https://api.cerebras.ai/v1",model:env.CEREBRAS_MODEL||"llama-3.3-70b",secret:"CEREBRAS_API_KEY"},
     deepseek:{configured:!!env.DEEPSEEK_API_KEY,base:"https://api.deepseek.com/v1",model:env.DEEPSEEK_MODEL||"deepseek-chat",secret:"DEEPSEEK_API_KEY"}
    };
    return json({providers:Object.fromEntries(Object.entries(providers).map(([k,v])=>[k,{configured:v.configured,model:v.model}]))},200,origin);
   }
  if(request.method!=="POST")return json({error:"Not found"},404,origin);
  if(limited(request))return json({error:"Calvin is busy. Please wait a minute and try again."},429,origin);
  let body;
  try {const raw=await request.text();if(raw.length>20000)return json({error:"Message is too large."},413,origin);body=JSON.parse(raw);}
  catch{return json({error:"Invalid JSON request."},400,origin);}
  const message=String(body.message||"").trim().slice(0,4000);
  if(!message)return json({error:"Please enter a message."},400,origin);
  try {

   if(url.pathname==="/v1/plugin-chat") {
    if(!pluginAuthorized(request,env))return json({error:"Plugin access is locked. Configure CALVIN_ACCESS_TOKEN and send it as a Bearer token."},401,origin);
    const id=String(body.provider||"");
    const configs={openai:{key:env.OPENAI_API_KEY,base:"https://api.openai.com/v1",model:env.OPENAI_MODEL||"gpt-4.1-mini"},groq:{key:env.GROQ_API_KEY,base:"https://api.groq.com/openai/v1",model:env.GROQ_MODEL||"llama-3.3-70b-versatile"},openrouter:{key:env.OPENROUTER_API_KEY,base:"https://openrouter.ai/api/v1",model:env.OPENROUTER_MODEL||"openrouter/auto"},together:{key:env.TOGETHER_API_KEY,base:"https://api.together.xyz/v1",model:env.TOGETHER_MODEL||"meta-llama/Llama-3.3-70B-Instruct-Turbo"},cerebras:{key:env.CEREBRAS_API_KEY,base:"https://api.cerebras.ai/v1",model:env.CEREBRAS_MODEL||"llama-3.3-70b"},deepseek:{key:env.DEEPSEEK_API_KEY,base:"https://api.deepseek.com/v1",model:env.DEEPSEEK_MODEL||"deepseek-chat"}};
    const p=configs[id];if(!p)return json({error:"Unknown provider."},400,origin);if(!p.key)return json({error:"Provider is not configured. Add its API key as a Cloudflare Worker secret."},400,origin);
    const upstream=await fetch(p.base+"/chat/completions",{method:"POST",headers:{"Authorization":"Bearer "+p.key,"Content-Type":"application/json"},body:JSON.stringify({model:p.model,messages:[{role:"system",content:SYSTEM},{role:"user",content:message}],temperature:0.3,max_tokens:outputBudget(message)})});
    const result=await upstream.json();if(!upstream.ok)return json({error:"Provider request failed.",detail:String(result?.error?.message||upstream.statusText).slice(0,220)},502,origin);
    const response=result?.choices?.[0]?.message?.content;if(!response)return json({error:"Provider returned no answer."},502,origin);
    return json({response,provider:id,model:p.model},200,origin);
   }
   if(url.pathname==="/v1/website") {
    const prompt="Create a complete, polished, responsive, production-quality single-file website from this brief. Return ONLY valid HTML, beginning with <!doctype html>. Include all CSS and JavaScript inline; no external build tools, no placeholder copy, no markdown fences. Make it mobile-first, accessible, visually distinctive, with working navigation and interactive controls appropriate to the brief. Use semantic HTML, safe DOM APIs, and no secrets or external tracking. Mark unknown contact details as editable placeholders. Brief: "+message;
    const html=await generate(env,[{role:"system",content:"You are a senior frontend engineer. Output a complete standalone HTML document only. Do not explain your output."},{role:"user",content:prompt}],3500);
    const cleaned=html.trim().replace(/^\x60{3}(?:html)?\s*/i,"").replace(/\s*\x60{3}$/,"");
    if(!/^<!doctype html/i.test(cleaned)&&!/^<html[\s>]/i.test(cleaned))return json({error:"The website generator did not return a valid HTML document. Try a more specific brief."},502,origin);
    return json({html:cleaned,filename:"calvin-website.html",model:MODEL,engine:"calvin-website-builder-v1"},200,origin);
   }
   if(url.pathname==="/v1/chat") {
    const taskType=classifyTask(message);
    const response=await generate(env,[{role:"system",content:SYSTEM+" Task mode: "+taskType+". Select an appropriate expert perspective for this task and return the most useful complete answer. Keep continuity from recent conversation."},...cleanHistory(body.history),{role:"user",content:message}],outputBudget(message));
    return json({response,model:MODEL,taskType,engine:"calvin-core-v3"},200,origin);
   }
   if(url.pathname==="/v1/council") {
    // One model call instead of four: preserve council-style checks with lower cost and latency.
    const taskType=classifyTask(message);
    const synthesis=await generate(env,[
     {role:"system",content:SYSTEM+" Run a virtual expert council in one efficient pass. Consider: domain expert for "+taskType+"; an independent sceptic challenging assumptions and failure modes; a strategist proposing a feasible route; and a verification reviewer checking claims, calculations and safety. Resolve disagreements, separate evidence from assumptions, then give one consolidated answer with an actionable plan and verification checklist. Do not pretend separate agents or tools actually ran."},
     ...cleanHistory(body.history),
     {role:"user",content:message}
    ],outputBudget(message,true));
    return json({perspectives:[],synthesis,model:MODEL,taskType,optimized:true,engine:"calvin-council-v3"},200,origin);
   }
   return json({error:"Unknown endpoint."},404,origin);
  } catch(error) {
   return json({error:"AI service is unavailable or the free daily allowance has been reached. Try again later.",detail:String(error?.message||error).slice(0,250)},503,origin);
  }
 }
};