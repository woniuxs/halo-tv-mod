// Run the actual shipped scripts against deliberately out-of-order responses.
import {readFileSync} from 'node:fs';
import {test} from 'node:test';
import assert from 'node:assert/strict';
import vm from 'node:vm';

const file = name => readFileSync(new URL('../../app/src/main/assets/web/'+name, import.meta.url), 'utf8');
const html = file('index.html'), router = file('halo.js');
function slice(source, start, end) {
  const a = source.indexOf(start), b = source.indexOf(end, a+1);
  assert(a >= 0 && b > a);
  return source.slice(a,b);
}
function setup() {
  const pending = [], statuses = [];
  const ignore = () => {};
  const context = vm.createContext({
    setTimeout, clearTimeout, AbortController, URLSearchParams, Date,
    state: {}, stateJson:'', arrRevision:0, render:ignore, toast:ignore, t:String, H:String,
    api: (path,body) => new Promise((resolve,reject) => pending.push({path,body,resolve,reject})),
    tab:'dashboard', document:{hidden:false}, base:'', previewButton:{setAttribute:ignore,removeAttribute:ignore},
    preview:{},previewState:{},URL:{createObjectURL:()=> 'blob:ok',revokeObjectURL:ignore}
  });
  vm.runInContext([
    slice(html,'async function readWithDeadline','function kidsRefused'),
    slice(html,'let pollRevision','/* Tabs'),
    slice(html,'async function pollState','function refresh()'),
    slice(router,'let writeTail','function settingRow('),
    slice(router,'let previewAt','const linkedWeather=')
  ].join('\n'), context);
  return {context,pending,statuses,poll:()=>context.pollState(()=>false,ok=>statuses.push(ok))};
}
const tick = () => new Promise(resolve => setImmediate(resolve));

test('bootstrap cannot overwrite newer saves and concurrent refreshes share a single flight', async () => {
  const {context:c,pending:p,poll,statuses}=setup();
  const stale=poll();
  await poll();
  assert.equal(p.length,1);
  const first=c.saveSetting('clock','1');
  const second=c.save('api/other',{key:'island'});
  await tick();
  assert.equal(p.length,2);
  assert.equal(p[1].body.get('key'),'clock');
  p[1].resolve({saved:true,n:1});
  assert.equal(await first,true);
  await tick();
  assert.equal(p[2].body.get('key'),'island');
  p[2].resolve({saved:true,n:2});
  assert.equal(await second,true);
  p[0].resolve({n:0});
  await stale;
  assert.equal(c.state.n,2);
  assert.deepEqual(statuses,[]);
  const fresh=poll();
  p[3].resolve({n:3});
  await fresh;
  assert.equal(c.state.n,3);
  assert.deepEqual(statuses,[true]);
});
test('late layout reads are ignored and transient write rejection does not lock the queue',async()=>{
  const {context:c,pending:p,poll}=setup();
  const old=poll();
  c.arrRevision++;
  p[0].resolve({n:0});
  await old;
  assert.equal(c.state.n,undefined);
  const a=c.save('a',{}),b=c.save('b',{});
  await tick();
  p[1].reject({definitelyRejected:true});
  assert.equal(await a,false);
  await tick();
  p[2].resolve({saved:true,n:4});
  assert.equal(await b,true);
  assert.equal(c.state.n,4);
});
test('deadlines release stuck reads even without AbortController and allow another preview',async()=>{
  const {context:c}=setup();
  c.AbortController=undefined;
  await assert.rejects(c.readWithDeadline(()=>new Promise(()=>{}),10),/timed out/);
  c.setTimeout=fn=>setTimeout(fn,10);
  c.fetch=async()=>({ok:true,blob:()=>new Promise(()=>{})});
  await c.refreshPreview(true);
  assert.equal(c.previewState.hidden,false);
  c.fetch=async()=>({ok:true,blob:async()=>({})});
  await c.refreshPreview(true);
  assert.equal(c.preview.src,'blob:ok');
});

test('sorting only reuses loaded images with the same key and artwork stamp', () => {
  const ctx=vm.createContext({base:'/device/',el:()=>({})});
  vm.runInContext(slice(html,'function tileImg(', 'async function lay('),ctx);
  const tile={key:'example / one',stamp:3};
  const first=ctx.tileImg(tile);
  assert.equal(first.src,'/device/tile/example%20%2F%20one?v=3');
  const images=new Map([[first.src,first]]);
  assert.notEqual(ctx.tileImg(tile,images),first);
  first.naturalWidth=352;
  assert.notEqual(ctx.tileImg({...tile,stamp:4},images),first);
  assert.equal(ctx.tileImg(tile,images),first);
  assert.equal(images.size,0);
});

function phoneMenu(lite,integrated=false) {
  const pages = {}, clicks = [], uploads = [], notices = [];
  const el = (tag, className, text) => ({
    tag, className, text, dataset: {}, children: [], classList: {add() {}},
    setAttribute(k,v) { this[k] = v; },
    append(...items) { this.children.push(...items); },
    prepend(...items) { this.children.unshift(...items); },
    insertBefore(item, next) { this.children.splice(this.children.indexOf(next), 0, item); },
    get lastChild() { return this.children.at(-1); },
  });
  const page = id => pages[id] ??= el('section');
  const ctx = vm.createContext({
    el, page, lite, integrated, H:k=>k, icon:k=>el('svg',k), dashboard:page('dashboard'),
    homeHeader:el('header'), previewNote:el('p'),previewButton:el('button','preview'),
    stageUpload:()=>clicks.push('stageUpload'), show:id=>clicks.push(id), mediaUploadPanel:id=>el('div',id),
    photoInput:'photos', $:selector=>selector, chooseMedia:(k,input)=>uploads.push([k,input]),
    state:{halo:{onlineVideoEnabled:false}}, toast:key=>notices.push(key),
  });
  vm.runInContext([
    slice(router, 'function routeRow(', 'const dashboard ='),
    slice(router, 'function homeAction(', 'function updateConnection('),
    slice(router, 'const galleryHost=', 'const localPhotoRoot='),
    slice(router, '// Browse online items', 'const apkCard ='),
  ].join('\n'), ctx);
  return {pages, clicks, uploads, notices, ctx};
}

for (const lite of [false, true]) {
  const edition = lite ? 'Lite' : 'Standard / Guard';
  test(edition+' gives each action one owner and keeps native shortcuts out of the embedded view', () => {
    for(const integrated of [false,true]){
      const {pages,clicks}=phoneMenu(lite,integrated);
      const [tv,preferences]=pages.dashboard.children;
      assert.equal(tv.children[1].className,'preview');
      assert.equal(tv.children.length,integrated?2:4);
      if(!integrated){
        const actions=tv.children[3];
        assert.equal(actions.className,'quick-actions');
        assert.deepEqual(actions.children.map(b=>b.dataset.page), ['looks','updateApk','donate','diagnostics']);
        actions.children.forEach(b=>b.onclick());
        assert.deepEqual(clicks.splice(0),['looks','updateApk','donate','diagnostics']);
      }
      const links=preferences.children[1].children;
      const ids=['clock','desktop','avatar',...(lite?[]:['island']),'remote',...(integrated?['about']:[])];
      assert.deepEqual(links.map(b=>b.dataset.route),ids);
      links.forEach(b=>b.onclick());
      assert.deepEqual(clicks,ids);
      assert.equal(pages.personalize,undefined);
      assert.equal(pages.appMenu,undefined);
    }
  });

  test(edition+' separates wallpaper libraries from the one confirmed upload flow',()=>{
    const {pages,clicks,notices,ctx}=phoneMenu(lite);
    assert.deepEqual(pages.looks.children.map(node=>node.className),['photo','video']);
    assert.equal(pages.static.children.length,1);
    if(lite)assert.equal(pages.live,undefined);
    else{
      const movie=pages.live.children[0].children[0];
      assert.equal(movie.dataset.library,'video');
      movie.onclick();
      assert.deepEqual(notices,['onlineVideoOff']);
      assert.deepEqual(clicks,[]);
      ctx.state.halo.onlineVideoEnabled=true;
      movie.onclick();
      assert.equal(clicks.pop(),'gallery');
    }
    const photos=pages.static.children[0].children[0];
    assert.equal(photos.dataset.library,'bing');
    photos.onclick();
    assert.equal(clicks.pop(),'gallery');
    assert.equal((router.match(/dataset.route='saver'/g)||[]).length,1);
    assert.doesNotMatch(router,/routeRow\('(?:looks|updateApk|saver|appMenu|personalize|family)'/);
  });
}

test('iPhone and desktop iPad can select APK, validation still runs for all clients', () => {
  const code = slice(router, 'const applePicker', 'apkInput.required') + '\n' +
               slice(router, 'function apkIssue(file)', 'apkInput.onchange');
  for (const [userAgent,platform,maxTouchPoints,apple] of [
    ['iPhone','iPhone',5,true], ['iPad','iPad',5,true], ['Safari','MacIntel',5,true],
    ['Chrome','MacIntel',0,false], ['Android','Linux',5,false]
  ]) {
    const c=vm.createContext({apkInput:{},navigator:{userAgent,platform,maxTouchPoints}});
    vm.runInContext(code,c);
    assert.equal(!c.apkInput.accept,apple);
    assert.equal(c.apkIssue({name:'HaloTV.APK',size:64*1024*1024}),'');
    assert.equal(c.apkIssue({name:'HaloTV.apk.zip',size:50}),'updateApkFile');
    for (const size of [0,64*1024*1024+1]) assert.equal(c.apkIssue({name:'a.apk',size}),'updateApkSize');
  }
});

test('local video order has stable mobile values and is absent from Lite', async () => {
  for (const lite of [false,true]) {
    const saved=[];
    const el = tag => ({tag, dataset:{}, children:[], append(child){this.children.push(child);}});
    const ctx=vm.createContext({lite,el,H:String,state:{halo:{localVideoOrder:2}},
      saveSetting:async(key,value)=>{ saved.push([key,value]); return value!=='9'; }});
    vm.runInContext(slice(router,'const opt=','let writeTail') +
        slice(router,'function settingRow(','function renderProfile(') +
        ';globalThis.liveFields=fields.live',ctx);
    if (lite) { assert.equal(ctx.liveFields.length,0); continue; }
    const field=ctx.liveFields.find(([key])=>key==='localVideoOrder');
    const select=ctx.settingRow(...field).children[1];
    assert.equal(select.value,'2');
    assert.deepEqual(select.children.map(o=>o.value),['0','2','1']);
    select.value='1';
    await select.onchange();
    assert.deepEqual(saved[0],['localVideoOrder','1']);
    select.value='9';
    await select.onchange();
    assert.equal(select.value,'2');
    assert.equal(select.disabled,false);
  }
});

for (const lite of [false, true]) {
  test((lite ? 'Lite' : 'Standard / Guard')+' imports one PIN-protected quiz pack and waits for TV verification', async () => {
    const {ctx, notices} = phoneMenu(lite);
    let body, closed = false;
    const uploads = [];
    Object.assign(ctx, {
      t: String, kidsPin: '', authorize: async () => false,
      openSheet(build) { body = ctx.el('section'); build(body); },
      closeSheet() { closed = true; },
      kidsRefused() { ctx.kidsPin = ''; },
      mediaRequest(path, file, type, progress, processing) {
        progress(100); processing();
        return new Promise(resolve => uploads.push({path, file, type, resolve}));
      },
    });
    vm.runInContext(slice(router, 'let voiceImportBusy', 'function numberField('), ctx);
    const row = ctx.voiceImportRow();
    await row.onclick();
    assert.equal(body, undefined);
    ctx.kidsPin = '1234';
    await row.onclick();
    const [, , picker, choose, status] = body.children;
    assert.equal(picker.type, 'file');
    assert.ok(!picker.multiple);
    const send = file => { picker.files = [file]; return picker.onchange(); };
    for (const file of [{name:'x.bin.zip',size:1}, {name:'x.bin',size:0}, {name:'x.bin',size:26214401}]) {
      await send(file);
      assert.equal(notices.pop(), 'voiceLimit');
    }
    assert.equal(uploads.length, 0);
    const pack = {name:'新题库.BIN',size:26214400};
    const first = send(pack);
    assert.equal(choose.disabled, true);
    assert.equal(status.textContent, 'media_processing');
    await send(pack);
    assert.equal(uploads.length, 1);
    assert.equal(uploads[0].path, 'api/kids/voice-pack.bin');
    assert.equal(uploads[0].type, 'application/octet-stream');
    assert.equal(uploads[0].file, pack);
    uploads[0].resolve({saved:false,reason:'invalid'});
    await first;
    assert.equal(notices.pop(), 'voiceInvalid');
    assert.equal(choose.disabled, false);
    const second = send(pack);
    uploads[1].resolve({saved:true});
    await second;
    assert.equal(notices.pop(), 'voiceDone');
    choose.isConnected = true;
    const third = send(pack);
    uploads[2].resolve({kidsLocked:true});
    await third;
    assert.equal(ctx.kidsPin, '');
    assert.equal(closed, true);
  });
}
