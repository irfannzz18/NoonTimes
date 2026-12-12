'use strict';
require('dotenv').config();
const express = require('express');
const helmet = require('helmet');
const session = require('express-session');
const PgSession = require('connect-pg-simple')(session);
const { Pool } = require('pg');
const bcrypt = require('bcryptjs');
const rateLimit = require('express-rate-limit');
const path = require('path');

const required = ['DATABASE_URL', 'SESSION_SECRET'];
for (const key of required) if (!process.env[key]) throw new Error(`Missing required environment variable: ${key}`);
const pool = new Pool({ connectionString: process.env.DATABASE_URL, ssl: process.env.NODE_ENV === 'production' ? { rejectUnauthorized: false } : false });
const app = express();
app.set('trust proxy', 1);
app.use(helmet({ contentSecurityPolicy: { directives: { defaultSrc: ["'self'"], styleSrc: ["'self'", "'unsafe-inline'", 'https://fonts.googleapis.com'], fontSrc: ["'self'", 'https://fonts.gstatic.com'], scriptSrc: ["'self'"], imgSrc: ["'self'", 'data:'] } } }));
app.use(express.json({ limit: '32kb' }));
app.use('/api', (_req,res,next) => { res.set('Cache-Control','no-store'); next(); });
app.use(express.urlencoded({ extended: false, limit: '16kb' }));
app.use(session({ store: new PgSession({ pool, tableName: 'user_sessions', createTableIfMissing: true }), secret: process.env.SESSION_SECRET, resave: false, saveUninitialized: false, cookie: { httpOnly: true, secure: process.env.NODE_ENV === 'production', sameSite: 'lax', maxAge: 1000 * 60 * 60 * 10 } }));
app.use('/api/auth', rateLimit({ windowMs: 15 * 60 * 1000, limit: 12, standardHeaders: true, legacyHeaders: false }));

async function initDb() {
  await pool.query(`CREATE TABLE IF NOT EXISTS users (
    id BIGSERIAL PRIMARY KEY, name VARCHAR(120) NOT NULL, email VARCHAR(254) UNIQUE NOT NULL,
    password_hash TEXT NOT NULL, role VARCHAR(20) NOT NULL CHECK (role IN ('school','supplier')),
    school_name VARCHAR(180), active BOOLEAN NOT NULL DEFAULT TRUE, created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
  );
  CREATE TABLE IF NOT EXISTS daily_reports (
    id BIGSERIAL PRIMARY KEY, school_id BIGINT NOT NULL REFERENCES users(id), report_date DATE NOT NULL,
    strengths JSONB NOT NULL, total_strength INTEGER NOT NULL CHECK (total_strength >= 0),
    menu_item VARCHAR(120) NOT NULL, school_day VARCHAR(20) NOT NULL DEFAULT 'full',
    note TEXT, submitted_at TIMESTAMPTZ NOT NULL DEFAULT NOW(), status VARCHAR(20) NOT NULL DEFAULT 'received',
    UNIQUE (school_id, report_date)
  );
  CREATE INDEX IF NOT EXISTS daily_reports_date_idx ON daily_reports(report_date DESC);`);
  if (process.env.SEED_SUPPLIER_EMAIL && process.env.SEED_SUPPLIER_PASSWORD) {
    const email = process.env.SEED_SUPPLIER_EMAIL.toLowerCase();
    const exists = await pool.query('SELECT id FROM users WHERE email=$1', [email]);
    if (!exists.rowCount) {
      const hash = await bcrypt.hash(process.env.SEED_SUPPLIER_PASSWORD, 12);
      await pool.query('INSERT INTO users(name,email,password_hash,role) VALUES($1,$2,$3,$4)', [process.env.SEED_SUPPLIER_NAME || 'Supplier Admin', email, hash, 'supplier']);
    }
  }
}
const menu = { Monday: 'Lemon Rice', Tuesday: 'Veg Pulao', Wednesday: 'Bisi Bele Bath', Thursday: 'Tomato Rice', Friday: 'Sweet + Pulao', Saturday: 'School confirmation required' };
function auth(req,res,next) { if (!req.session.user) return res.status(401).json({error:'Please sign in.'}); next(); }
function role(name) { return (req,res,next) => req.session.user?.role === name ? next() : res.status(403).json({error:'You do not have access to this area.'}); }
function todayLocal() { return new Intl.DateTimeFormat('en-CA', { timeZone: process.env.APP_TIMEZONE || 'Asia/Kolkata' }).format(new Date()); }
function dayName(date) { return new Intl.DateTimeFormat('en-US',{weekday:'long',timeZone:'UTC'}).format(new Date(`${date}T12:00:00Z`)); }
app.get('/api/health', async (_req,res) => { try { await pool.query('SELECT 1'); res.json({ok:true,service:'NoonBytes'}); } catch { res.status(503).json({ok:false}); } });
app.post('/api/auth/register-school', async (req,res) => {
  const {name,email,password,schoolName} = req.body || {};
  if (![name,email,password,schoolName].every(v => typeof v === 'string' && v.trim()) || password.length < 10 || password.length > 100) return res.status(400).json({error:'Enter all details. Password must be at least 10 characters.'});
  try { const hash = await bcrypt.hash(password,12); const result = await pool.query("INSERT INTO users(name,email,password_hash,role,school_name) VALUES($1,$2,$3,'school',$4) RETURNING id,name,email,role,school_name",[name.trim(),email.trim().toLowerCase(),hash,schoolName.trim()]); await new Promise((resolve,reject)=>req.session.regenerate(err=>err?reject(err):resolve())); req.session.user=result.rows[0]; req.session.save(err=>{ if(err) return res.status(500).json({error:'Account created but sign-in could not be saved. Please sign in.'}); res.status(201).json({user:req.session.user}); }); }
  catch(e) { if(e.code==='23505') return res.status(409).json({error:'An account with this email already exists.'}); console.error(e); res.status(500).json({error:'Could not create account.'}); }
});
app.post('/api/auth/login', async (req,res) => {
  const {email,password} = req.body || {}; if(typeof email!=='string'||typeof password!=='string') return res.status(400).json({error:'Enter email and password.'});
  try { const q=await pool.query('SELECT id,name,email,password_hash,role,school_name,active FROM users WHERE email=$1',[email.trim().toLowerCase()]); const u=q.rows[0]; if(!u||!u.active||!(await bcrypt.compare(password,u.password_hash))) return res.status(401).json({error:'Email or password is incorrect.'}); delete u.password_hash; delete u.active; await new Promise((resolve,reject)=>req.session.regenerate(err=>err?reject(err):resolve())); req.session.user=u; req.session.save(err=>{ if(err) return res.status(500).json({error:'Sign-in could not be saved. Please try again.'}); res.json({user:u}); }); } catch(e){console.error(e);res.status(500).json({error:'Sign in failed.'});}
});
app.post('/api/auth/logout', (req,res)=>req.session.destroy(()=>res.json({ok:true})));
app.get('/api/me',auth,(req,res)=>res.json({user:req.session.user,today:todayLocal(),menu}));
app.post('/api/reports',auth,role('school'),async(req,res)=>{
  const {strengths,schoolDay='full',note=''}=req.body||{}; const date=todayLocal(); const weekday=dayName(date);
  if(!strengths||typeof strengths!=='object'||Array.isArray(strengths)) return res.status(400).json({error:'Enter class strengths.'});
  const clean={}; let total=0;
  for(let i=1;i<=10;i++){const n=strengths[String(i)]; if(!Number.isInteger(n)||n<0||n>5000) return res.status(400).json({error:`Enter a valid whole-number strength for Class ${i}.`}); clean[String(i)]=n; total+=n;}
  if(schoolDay!=='full'&&schoolDay!=='half') return res.status(400).json({error:'Choose full day or half day.'});
  if(weekday==='Saturday'&&schoolDay==='half') return res.status(400).json({error:'Half-day Saturday does not require a supplier report.'});
  if(weekday==='Sunday') return res.status(400).json({error:'Sunday reports are not enabled.'});
  const menuItem=menu[weekday]; if(weekday==='Saturday'&&schoolDay==='full'&&typeof note!=='string') return res.status(400).json({error:'Confirm the Saturday school day.'});
  const hour=Number(new Intl.DateTimeFormat('en-GB',{timeZone:process.env.APP_TIMEZONE||'Asia/Kolkata',hour:'2-digit',hourCycle:'h23'}).format(new Date()));
  try { const q=await pool.query(`INSERT INTO daily_reports(school_id,report_date,strengths,total_strength,menu_item,school_day,note,status)
    VALUES($1,$2,$3,$4,$5,$6,$7,$8) RETURNING id,report_date,strengths,total_strength,menu_item,school_day,submitted_at,status`,[req.session.user.id,date,JSON.stringify(clean),total,menuItem,schoolDay,String(note).slice(0,500),hour<11?'received':'late']); res.status(201).json({report:q.rows[0],message:hour<11?'Report received by supplier.':'Report submitted after the 11:00 AM deadline and marked late.'}); }
  catch(e){if(e.code==='23505') return res.status(409).json({error:'A report has already been submitted for today. Contact the supplier to correct it.'}); console.error(e);res.status(500).json({error:'Report could not be submitted.'});}
});
app.get('/api/reports/mine',auth,role('school'),async(req,res)=>{try{const q=await pool.query('SELECT id,report_date,strengths,total_strength,menu_item,school_day,submitted_at,status FROM daily_reports WHERE school_id=$1 ORDER BY report_date DESC LIMIT 90',[req.session.user.id]);res.json({reports:q.rows});}catch(e){console.error(e);res.status(500).json({error:'Could not load reports.'});}});
app.get('/api/supplier/reports',auth,role('supplier'),async(req,res)=>{try{const date=typeof req.query.date==='string'?req.query.date:todayLocal();const q=await pool.query(`SELECT r.id,r.report_date,r.strengths,r.total_strength,r.menu_item,r.school_day,r.note,r.submitted_at,r.status,u.school_name,u.name AS contact_name FROM daily_reports r JOIN users u ON u.id=r.school_id WHERE r.report_date=$1 ORDER BY u.school_name`,[date]);res.json({date,reports:q.rows,school_count:q.rowCount,total_lunch_boxes:q.rows.reduce((s,r)=>s+r.total_strength,0)});}catch(e){console.error(e);res.status(500).json({error:'Could not load supplier reports.'});}});
app.get('/api/supplier/history',auth,role('supplier'),async(req,res)=>{try{const q=await pool.query(`SELECT r.report_date,r.total_strength,r.menu_item,r.status,u.school_name FROM daily_reports r JOIN users u ON u.id=r.school_id ORDER BY r.report_date DESC LIMIT 180`);res.json({reports:q.rows});}catch(e){console.error(e);res.status(500).json({error:'Could not load history.'});}});
app.use(express.static(path.join(__dirname,'..','public')));
app.get('*',(req,res)=>res.sendFile(path.join(__dirname,'..','public','index.html')));
const port=Number(process.env.PORT)||3000;
initDb().then(()=>app.listen(port,'0.0.0.0',()=>console.log(`NoonBytes listening on ${port}`))).catch(e=>{console.error('Startup failed:',e);process.exit(1);});
process.on('SIGTERM',async()=>{await pool.end();process.exit(0);});
