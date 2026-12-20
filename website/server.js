import express from 'express';
import mysql from 'mysql2/promise';
import helmet from 'helmet';
import rateLimit from 'express-rate-limit';
import path from 'node:path';
import { timingSafeEqual } from 'node:crypto';
import { fileURLToPath } from 'node:url';

const app = express();
const here = path.dirname(fileURLToPath(import.meta.url));
const pool = mysql.createPool({host:process.env.DB_HOST||'127.0.0.1',port:Number(process.env.DB_PORT||3306),user:process.env.DB_USER||'nexus_web',password:process.env.DB_PASSWORD||'',database:process.env.DB_NAME||'nexus',waitForConnections:true,connectionLimit:10,queueLimit:50,decimalNumbers:true,enableKeepAlive:true});
const kits = new Set((process.env.KITS||'sword,nodebuff,boxing,sumo').split(',').map(k=>k.trim().toLowerCase()).filter(Boolean));
const serverIp = process.env.SERVER_IP || 'play.example.net';
const NAME_RE = /^[A-Za-z0-9_]{3,16}$/;
const tier = r => r>=2200?'CHALLENGER':r>=1900?'MASTER':r>=1650?'DIAMOND':r>=1400?'PLATINUM':r>=1200?'GOLD':r>=1000?'SILVER':'BRONZE';
app.disable('x-powered-by');
// Set TRUST_PROXY=1 when running behind one reverse proxy (Coolify/Traefik/nginx) so rate limits see real client IPs.
app.set('trust proxy', Number(process.env.TRUST_PROXY||0));
app.use(helmet({contentSecurityPolicy:{directives:{defaultSrc:["'self'"],styleSrc:["'self'","'unsafe-inline'",'https://fonts.googleapis.com'],fontSrc:["'self'",'https://fonts.gstatic.com'],scriptSrc:["'self'"],imgSrc:["'self'",'data:'],connectSrc:["'self'"]}}}));
app.use(express.json({limit:'16kb'}));
app.use('/api',rateLimit({windowMs:60_000,limit:120,standardHeaders:true,legacyHeaders:false}));
app.use(express.static(path.join(here,'public'),{fallthrough:true,maxAge:process.env.NODE_ENV==='production'?'1h':0}));
app.get('/api/health', async (_req,res)=>{try{await pool.query('SELECT 1');res.json({ok:true,network:'NEXUS'});}catch{res.status(503).json({ok:false});}});
app.get('/api/kits',(_req,res)=>res.json([...kits]));
app.get('/api/config',(_req,res)=>res.json({ip:serverIp,kits:[...kits]}));
app.get('/api/ladder',async(req,res)=>{
  const kit=String(req.query.kit||'sword').toLowerCase(); if(!kits.has(kit))return res.status(400).json({error:'Unknown kit'});
  const limit=Math.min(100,Math.max(1,Number(req.query.limit)||50));
  try{const [rows]=await pool.query('SELECT uuid,name,kit,rating,wins,losses,streak,best_streak,updated_at FROM ranked_stats WHERE kit=? ORDER BY rating DESC,wins DESC LIMIT ?', [kit,limit]);res.json({kit,players:rows.map((p,i)=>({...p,position:i+1,tier:tier(p.rating),winRate:p.wins+p.losses?Math.round(p.wins/(p.wins+p.losses)*1000)/10:0}))});}catch(e){res.status(503).json({error:'Ladder temporarily unavailable'});}
});
app.get('/api/player/:name',async(req,res)=>{
  const name=String(req.params.name);
  if(!NAME_RE.test(name))return res.status(400).json({error:'Invalid username'});
  try{const [rows]=await pool.execute('SELECT uuid,name,kit,rating,wins,losses,streak,best_streak,updated_at FROM ranked_stats WHERE name=? ORDER BY rating DESC',[name]);if(!rows.length)return res.status(404).json({error:'Player not found'});res.json({name:rows[0].name,uuid:rows[0].uuid,profiles:rows.map(p=>({...p,tier:tier(p.rating),winRate:p.wins+p.losses?Math.round(p.wins/(p.wins+p.losses)*1000)/10:0}))});}catch{res.status(503).json({error:'Profiles temporarily unavailable'});}
});
app.get('/api/matches',async(req,res)=>{const kit=String(req.query.kit||'sword').toLowerCase();if(!kits.has(kit))return res.status(400).json({error:'Unknown kit'});try{const [rows]=await pool.execute('SELECT m.kit,m.winner_rating_change,m.loser_rating_change,m.played_at,w.name AS winner,l.name AS loser FROM ranked_matches m LEFT JOIN ranked_stats w ON w.uuid=m.winner_uuid AND w.kit=m.kit LEFT JOIN ranked_stats l ON l.uuid=m.loser_uuid AND l.kit=m.kit WHERE m.kit=? ORDER BY m.played_at DESC LIMIT 20',[kit]);res.json(rows);}catch{res.status(503).json({error:'Match feed unavailable'});}});

app.get('/api/compare',async(req,res)=>{
  const names=String(req.query.players||'').split(',').map(v=>v.trim()).filter(Boolean);
  const kit=String(req.query.kit||'sword').toLowerCase();
  if(names.length!==2||names.some(n=>! /^[A-Za-z0-9_]{3,16}$/.test(n)))return res.status(400).json({error:'Provide exactly two valid Minecraft usernames.'});
  if(!kits.has(kit))return res.status(400).json({error:'Unknown kit'});
  try{
    const [rows]=await pool.execute('SELECT uuid,name,kit,rating,wins,losses,streak,best_streak FROM ranked_stats WHERE kit=? AND name IN (?,?)',[kit,names[0],names[1]]);
    const byName=new Map(rows.map(r=>[r.name.toLowerCase(),r]));
    const players=names.map(name=>{const p=byName.get(name.toLowerCase());return p?{...p,tier:tier(p.rating),winRate:p.wins+p.losses?Math.round(p.wins/(p.wins+p.losses)*1000)/10:0}:null;});
    if(players.some(p=>!p))return res.status(404).json({error:'One or both players have no ranked record for this kit.'});
    res.json({kit,players});
  }catch{res.status(503).json({error:'Comparison temporarily unavailable'});}
});
app.get('/api/rivalries',async(req,res)=>{
  const name=String(req.query.name||'').trim(); const kit=String(req.query.kit||'sword').toLowerCase();
  if(!/^[A-Za-z0-9_]{3,16}$/.test(name)||!kits.has(kit))return res.status(400).json({error:'Valid name and kit are required'});
  try{
    const [rows]=await pool.execute(`SELECT r.kit,r.games,r.a_wins,r.b_wins,r.last_played,sa.name AS player_a_name,sb.name AS player_b_name
      FROM ranked_rivalries r LEFT JOIN ranked_stats sa ON sa.uuid=r.player_a AND sa.kit=r.kit
      LEFT JOIN ranked_stats sb ON sb.uuid=r.player_b AND sb.kit=r.kit
      WHERE r.kit=? AND (sa.name=? OR sb.name=?) ORDER BY r.games DESC,r.last_played DESC LIMIT 20`,[kit,name,name]);
    res.json({name,kit,rivalries:rows.map(r=>({...r,opponent:(r.player_a_name||'') .toLowerCase()===name.toLowerCase()?r.player_b_name:r.player_a_name}))});
  }catch{res.status(503).json({error:'Rivalries temporarily unavailable'});}
});
app.get('/api/seasons',async(_req,res)=>{
  try{const [rows]=await pool.query('SELECT season_id,season_name,starts_at,ends_at,status FROM network_seasons ORDER BY season_id DESC LIMIT 20');res.json({seasons:rows});}
  catch{res.status(503).json({error:'Season archive unavailable'});}
});


// Live match directory. Backends can publish via the internal endpoints below;
// public reads never expose player UUIDs or internal credentials.
app.get('/api/live-matches', async (req,res)=>{
  const game=String(req.query.game||'').toLowerCase();
  if(game && !/^[a-z0-9_-]{2,24}$/.test(game)) return res.status(400).json({error:'Invalid game'});
  try{
    const params=[]; let where="heartbeat_at >= NOW() - INTERVAL 90 SECOND AND state IN ('WAITING','STARTING','PLAYING')";
    if(game){where+=' AND game=?';params.push(game);}
    const [rows]=await pool.execute(`SELECT match_id,game,mode,backend,map_name,state,players,max_players,started_at,heartbeat_at FROM live_matches WHERE ${where} ORDER BY game,mode,started_at DESC LIMIT 100`,params);
    res.json({matches:rows,staleAfterSeconds:90});
  }catch{res.status(503).json({error:'Live match directory unavailable'});}
});

function authorizedInternal(req){
  const expected=process.env.NEXUS_MATCH_API_KEY||'';
  const supplied=String(req.get('authorization')||'').replace(/^Bearer\s+/i,'');
  if(expected.length<24 || supplied.length!==expected.length) return false;
  try{return timingSafeEqual(Buffer.from(supplied),Buffer.from(expected));}catch{return false;}
}
function requireInternal(req,res,next){if(!authorizedInternal(req))return res.status(401).json({error:'Unauthorized'});next();}
const MATCH_STATES=new Set(['WAITING','STARTING','PLAYING','ENDING','FINISHED']);
app.post('/api/internal/matches/heartbeat',requireInternal,async(req,res)=>{
  const b=req.body||{};
  const matchId=String(b.matchId||''); const game=String(b.game||'').toLowerCase();
  const mode=String(b.mode||'').toLowerCase(); const backend=String(b.backend||'');
  const mapName=String(b.mapName||''); const state=String(b.state||'').toUpperCase();
  const players=Number(b.players); const maxPlayers=Number(b.maxPlayers);
  if(!/^[A-Za-z0-9_-]{3,64}$/.test(matchId)||!/^[a-z0-9_-]{2,24}$/.test(game)||!/^[a-z0-9_-]{2,32}$/.test(mode)||!/^[A-Za-z0-9_-]{2,64}$/.test(backend)||mapName.length>64||!MATCH_STATES.has(state)||!Number.isInteger(players)||players<0||players>500||!Number.isInteger(maxPlayers)||maxPlayers<0||maxPlayers>500||players>maxPlayers&&maxPlayers>0){
    return res.status(400).json({error:'Invalid match payload'});
  }
  const startedAt=b.startedAt?new Date(b.startedAt):null;
  if(b.startedAt && Number.isNaN(startedAt.getTime())) return res.status(400).json({error:'Invalid startedAt'});
  try{
    await pool.execute(`INSERT INTO live_matches(match_id,game,mode,backend,map_name,state,players,max_players,started_at,heartbeat_at)
      VALUES(?,?,?,?,?,?,?,?,?,NOW()) ON DUPLICATE KEY UPDATE game=VALUES(game),mode=VALUES(mode),backend=VALUES(backend),map_name=VALUES(map_name),state=VALUES(state),players=VALUES(players),max_players=VALUES(max_players),started_at=COALESCE(VALUES(started_at),started_at),heartbeat_at=NOW()`,
      [matchId,game,mode,backend,mapName,state,players,maxPlayers,startedAt]);
    res.status(202).json({ok:true,matchId});
  }catch{res.status(503).json({error:'Could not publish match heartbeat'});}
});
app.post('/api/internal/matches/finish',requireInternal,async(req,res)=>{
  const matchId=String(req.body?.matchId||'');
  if(!/^[A-Za-z0-9_-]{3,64}$/.test(matchId)) return res.status(400).json({error:'Invalid matchId'});
  try{const [result]=await pool.execute("UPDATE live_matches SET state='FINISHED',heartbeat_at=NOW() WHERE match_id=?",[matchId]);
    if(!result.affectedRows)return res.status(404).json({error:'Match not found'});
    res.json({ok:true,matchId});
  }catch{res.status(503).json({error:'Could not finish match'});}
});

app.use('/api',(_req,res)=>res.status(404).json({error:'Not found'}));
app.get('*',(_req,res)=>res.sendFile(path.join(here,'public','index.html')));
app.use((err,_req,res,_next)=>{console.error('Unhandled web error:',err.message);res.status(500).json({error:'Internal server error'});});
const port=Number(process.env.PORT||3000);app.listen(port,()=>console.log(`NEXUS web listening on :${port}`));
