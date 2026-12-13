let pipeline,modelKey,lib;
const models={owlv2:'onnx-community/owlv2-base-patch16-ONNX',owlvit:'onnx-community/owlvit-base-patch32-ONNX'};
function detail(e){return typeof e==='number'?'Číselná výnimka ONNX/WASM ('+e+')':String(e?.message||e)}
self.onmessage=async({data:m})=>{let stage='import';try{
const key=m.model+'|'+m.device+'|'+m.dtype;
if(!lib){lib=await import('https://cdn.jsdelivr.net/npm/@huggingface/transformers@3.8.1');lib.env.allowLocalModels=false;lib.env.backends.onnx.wasm.numThreads=1;lib.env.backends.onnx.wasm.proxy=false;}
if(!pipeline||modelKey!==key){stage='initialization';self.postMessage({kind:'stage',stage,model:m.model,device:m.device});if(pipeline)await pipeline.dispose();pipeline=null;pipeline=await lib.pipeline('zero-shot-object-detection',models[m.model],{device:m.device,dtype:m.dtype,progress_callback:p=>self.postMessage({kind:'progress',p})});modelKey=key;}
stage='inference';self.postMessage({kind:'stage',stage,model:m.model,device:m.device});
const rgba=new Uint8Array(m.pixels),rgb=new Uint8Array(m.width*m.height*3);for(let i=0,j=0;i<rgba.length;i+=4,j+=3){rgb[j]=rgba[i];rgb[j+1]=rgba[i+1];rgb[j+2]=rgba[i+2];}
const image=new lib.RawImage(rgb,m.width,m.height,3);
const raw=await pipeline(image,m.prompts,{threshold:m.threshold,percentage:false,topk:100});
self.postMessage({kind:'result',raw,model:m.model,device:m.device,dtype:m.dtype});
}catch(e){console.error('Road Vision detector',stage,e);self.postMessage({kind:'error',stage,message:detail(e),stack:e?.stack||null});}};
