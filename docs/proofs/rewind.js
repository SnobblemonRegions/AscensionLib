// Proof for idea 'Rewind' in docs/IDEAS.md. Usage: node rewind.js <absolute path to a server's extracted run/showdown folder>
// Plays small battles on Cobblemon's own simulator, checks every turn can be resumed exactly, then finds turning points. About a minute.
const path=require('path');const d=process.argv[2];
const {Dex}=require(path.join(d,'sim/dex.js'));
const {Battle}=require(path.join(d,'sim/battle.js'));
let uid=0;const mk=(sp,mv)=>({name:sp,species:sp,uuid:'u'+(++uid),level:50,ability:Object.values(Dex.species.get(sp).abilities)[0],item:'',nature:'Serious',gender:'M',evs:{hp:84,atk:84,def:84,spa:84,spd:84,spe:84},ivs:{hp:31,atk:31,def:31,spa:31,spd:31,spe:31},moves:mv.split(','),movesInfo:mv.split(',').map(()=>({pp:10,maxPp:10}))});
const T=()=>[[mk('Charizard','flamethrower,airslash,dragonpulse,roost'),mk('Gengar','shadowball,sludgebomb,thunderbolt,hypnosis'),mk('Swampert','earthquake,waterfall,icebeam,protect')],[mk('Venusaur','gigadrain,sludgebomb,sleeppowder,earthquake'),mk('Gyarados','waterfall,crunch,earthquake,dragondance'),mk('Alakazam','psychic,shadowball,focusblast,recover')]];
let s=7;const R=()=>(s=(s*1103515245+12345)&0x7fffffff)/0x7fffffff;
const pick=a=>a[Math.floor(R()*a.length)];
function opts(side){const r=side.activeRequest;if(!r||r.wait)return[null];const sw=side.pokemon.map((p,i)=>[p,i+1]).filter(([p])=>!p.fainted&&!p.isActive).map(([p])=>'switch '+p.uuid);
 if(r.forceSwitch)return sw.length?sw:['pass'];const a=r.active[0];const m=a.moves.map((x,i)=>x.disabled?null:'move '+(i+1)).filter(Boolean);return a.trapped?m:m.concat(sw)}
// sensible-ish policy: mostly best estimated damage, sometimes something else
function policy(b,side){const o=opts(side);if(o[0]===null)return null;if(side.activeRequest.forceSwitch||R()<.2)return pick(o);
 const me=side.active[0],foe=side.foe.active[0];let best=null,bv=-1;for(const c of o){if(!c.startsWith('move'))continue;const mv=b.dex.moves.get(side.activeRequest.active[0].moves[+c.slice(5)-1].id);
 let v=mv.basePower||10;if(!b.dex.getImmunity(mv.type,foe))v=0;else v*=2**b.dex.getEffectiveness(mv.type,foe);if(me.hasType(mv.type))v*=1.5;if(v>bv){bv=v;best=c}}return best||pick(o)}
function step(b,c1){const a=c1!==undefined?c1:policy(b,b.p1);const z=policy(b,b.p2);if(a)b.choose('p1',a)||b.choose('p1','default');if(z)b.choose('p2',z)||b.choose('p2','default');if(!a&&!z)throw Error('stuck');return[a,z]}
const play=b=>{let g=0;while(!b.ended&&g++<150)step(b);return b.winner};
const clone=j=>Battle.fromJSON(j);
let out={battles:0,exact:0,checked:0,puzzles:0,lost:0},ex=[],ms=[],kb=[];const t0=Date.now();
for(let n=0;n<14&&Date.now()-t0<95000;n++){const b=new Battle({formatid:'gen9customgame',seed:[n+1,2,3,4]});const [A,B]=T();b.setPlayer('p1',{name:'Player',team:A});b.setPlayer('p2',{name:'Rival',team:B});
 let snaps=[],acts=[],g=0;if(b.requestState==='teampreview')b.makeChoices('default','default');
 while(!b.ended&&g++<150){snaps.push(JSON.stringify(b.toJSON()));acts.push(step(b))}
 out.battles++;kb.push(snaps[snaps.length>>1].length/1024);
 // exactness: from every snapshot, replay recorded choices
 for(let i=0;i<snaps.length;i++){const c=clone(snaps[i]);for(let k=i;k<acts.length;k++){const[a,z]=acts[k];if(a)c.choose('p1',a)||c.choose('p1','default');if(z)c.choose('p2',z)||c.choose('p2','default')}
  out.checked++;if(c.winner===b.winner&&c.turn===b.turn&&c.log.filter(l=>!l.startsWith('|t:')).join()===b.log.filter(l=>!l.startsWith('|t:')).join())out.exact++}
 if(b.winner==='Player')continue;out.lost++;const N=24;const t1=Date.now();let found=null;
 for(let i=0;i<snaps.length;i++){const c0=clone(snaps[i]);if(c0.p1.activeRequest.forceSwitch||c0.p1.activeRequest.wait)continue;const res=opts(c0.p1).map(o=>{let w=0;for(let k=0;k<N;k++){const c=clone(snaps[i]);c.resetRNG([k+1,n+9,i+5,77]);step(c,o);if(play(c)==='Player')w++}
   const p=c0.p1.active[0];return{o:o.startsWith('move')?c0.p1.activeRequest.active[0].moves[+o.slice(5)-1].move:'switch to '+c0.p1.pokemon.find(p=>p.uuid===o.slice(7)).name,raw:o,w:w/N}}).sort((x,y)=>y.w-x.w);
  const got=res.find(r=>r.raw===acts[i][0]);if(got&&res[0].w>=.75&&got.w<=.4&&res[0].w-(res[1]?res[1].w:0)>=.2)found={battle:n,turn:c0.turn,us:c0.p1.active[0].name+' '+c0.p1.active[0].hp,foe:c0.p2.active[0].name+' '+c0.p2.active[0].hp,played:got.o+' '+Math.round(got.w*100)+'%',best:res[0].o+' '+Math.round(res[0].w*100)+'%',next:res[1].o+' '+Math.round(res[1].w*100)+'%'};if(found&&found.battle===n&&found.turn===c0.turn){const keep=s;s=987654+n;found.recheck=[res[0],res[1],got].map(r=>{let w=0;for(let k=0;k<400;k++){const c=clone(snaps[i]);c.resetRNG([k+5000,n+1,i+1,99]);step(c,r.raw);if(play(c)==='Player')w++}return r.o+' '+(w/4).toFixed(1)+'%'});s=keep}}
 ms.push(Date.now()-t1);if(found){out.puzzles++;ex.push(found)}}
console.log(JSON.stringify(out));console.log('secs per lost battle',ms.map(x=>(x/1000).toFixed(1)).join(' '),'snapshot KB',Math.max(...kb).toFixed(0));ex.forEach(e=>console.log(JSON.stringify(e)));
