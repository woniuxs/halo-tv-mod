/* Loaded on the family page only. Answers are fetched with the parent's PIN and kept in memory. */
'use strict';
window.haloParentQuestions = function ({root, el, H, t, lang, api, toast, authorize, hasPin, pinSet}) {
 const MAX_BANKS=6, MAX_QUESTIONS=1000, MAX_IMPORT_BYTES=2097152, PAGE_SIZE=20;
 const words = {
  builtinCount:['电视内置 {n} 道题，覆盖 8 个年龄段、6 个科目。','The TV includes {n} questions across 8 age groups and 6 subjects.','На ТВ {n} встроенных вопросов для 8 возрастных групп по 6 предметам.','На ТВ {n} вбудованих запитань для 8 вікових груп із 6 предметів.','Теледидарда 8 жас тобы мен 6 пәнге арналған {n} сұрақ бар.'],
  intro:['每轮题数由家长设置。优先使用选中的题库，不足时按电视设置的年级和科目补齐。修改从下一轮生效。','Set the round size in Kids mode. The selected bank comes first. Any gaps use the TV’s grade and subject. Changes start next round.','Число вопросов задают родители. Сначала берём их из выбранного набора, остальные — по классу и предмету с ТВ. Изменения действуют со следующего раунда.','Кількість запитань задають батьки. Спочатку беремо їх з обраного набору, решту — за класом і предметом з ТБ. Зміни діють з наступного раунду.','Сұрақ санын ата-ана белгілейді. Алдымен таңдалған жинақ қолданылады. Жетпегені теледидардағы сынып пен пәнге сай қосылады. Өзгеріс келесі айналымнан басталады.'],
  previous:['上一页','Previous','Назад','Назад','Артқа'],
  next:['下一页','Next','Далее','Далі','Келесі'],
  page:['第 {n} 页，共 {total} 页','Page {n} of {total}','Страница {n} из {total}','Сторінка {n} з {total}','{total} беттің {n}-беті'],
  append:['追加到「{name}」','Add to “{name}”','Добавить в «{name}»','Додати до «{name}»','«{name}» жинағына қосу'],
  summary:['新增 {added} 题 · 重复 {duplicates} 题 · 格式错误 {invalid} 题 · 超额 {overflow} 题','New {added} · Duplicates {duplicates} · Invalid {invalid} · Over limit {overflow}','Новых {added} · Дубликатов {duplicates} · Ошибок формата {invalid} · Сверх лимита {overflow}','Нових {added} · Повторів {duplicates} · Помилок формату {invalid} · Понад ліміт {overflow}','Жаңа {added} · Қайталанған {duplicates} · Қате {invalid} · Шектен асқан {overflow}'],
  skip:['仅导入有效的新题，保留题库里的原题。','Only valid new questions will be added. Existing questions are kept.','Будут добавлены только новые корректные вопросы. Старые останутся.','Додаються лише нові коректні запитання. Попередні залишаться.','Тек жарамды жаңа сұрақтар қосылады. Алдыңғылары сақталады.'],
  banks:['我的题库','Question banks','Мои наборы','Мої набори','Сұрақ жинақтары'],
  count:['自建题库已用 {n} / 1000 题，最多 6 套','{n} / 1000 questions · Up to 6 banks','{n} / 1000 вопросов · До 6 наборов','{n} / 1000 запитань · До 6 наборів','{n} / 1000 сұрақ · 6 жинаққа дейін'],
  addBank:['新建题库','New bank','Новый набор','Новий набір','Жаңа жинақ'],
  bankName:['题库名称','Bank name','Название набора','Назва набору','Жинақ атауы'],
  choose:['答题时使用这套题','Use this bank for quizzes','Использовать этот набор','Використовувати цей набір','Осы жинақты қолдану'],
  active:['使用中','In use','Выбран','Обрано','Қолданылуда'],
  noBank:['可以为每个孩子建一套题库，也可以导入家人分享的题库。','Create a bank for each child or import one shared by your family.','Создайте отдельный набор для каждого ребёнка или импортируйте готовый.','Створіть окремий набір для кожної дитини або імпортуйте готовий.','Әр балаға жеке жинақ жасаңыз немесе дайын жинақты импорттаңыз.'],
  empty:['先添加一道题，再开启使用。','Add a question to enable this bank.','Добавьте вопрос, чтобы включить набор.','Додайте запитання, щоб увімкнути набір.','Қосу үшін алдымен сұрақ жазыңыз.'],
  newQ:['添加题目','Add question','Добавить вопрос','Додати запитання','Сұрақ қосу'],
  edit:['编辑题目','Edit question','Изменить вопрос','Змінити запитання','Сұрақты өңдеу'],
  prompt:['题目','Question','Вопрос','Запитання','Сұрақ'],
  choices:['填写 2–4 个选项，并点选正确答案','Enter 2–4 options and select the correct answer','Введите 2–4 варианта и отметьте правильный','Введіть 2–4 варіанти та позначте правильний','2–4 нұсқа енгізіп, дұрыс жауапты таңдаңыз'],
  option:['选项','Option','Вариант','Варіант','Нұсқа'],
  correct:['正确答案','Correct answer','Верный ответ','Правильна відповідь','Дұрыс жауап'],
  save:['保存','Save','Сохранить','Зберегти','Сақтау'],
  rename:['重命名','Rename','Переименовать','Перейменувати','Атауын өзгерту'],
  remove:['删除','Delete','Удалить','Видалити','Жою'],
  removeAsk:['确定删除「{name}」？','Delete “{name}”?','Удалить «{name}»?','Видалити «{name}»?','«{name}» жойылсын ба?'],
  import:['导入题库','Import bank','Импорт набора','Імпорт набору','Жинақты импорттау'],
  export:['导出题库','Export bank','Экспорт набора','Експорт набору','Жинақты экспорттау'],
  importHelp:[
   '可选 HaloTV 的 JSON 文件或 CSV 表格，也可从表格软件复制后直接粘贴。每行一题，依次填题目、2–4 个选项和答案。答案可填 A–D、1–4 或选项原文。',
   'Choose a HaloTV JSON or CSV file, or paste spreadsheet cells. Each row holds a question, 2–4 choices and the answer (A–D, 1–4 or the exact choice).',
   'Выберите JSON HaloTV или CSV либо вставьте клетки таблицы. Строка: вопрос, 2–4 варианта, ответ (A–D, 1–4 или текст).',
   'Виберіть JSON HaloTV або CSV чи вставте клітинки таблиці. Рядок: запитання, 2–4 варіанти, відповідь (A–D, 1–4 або текст).',
   'HaloTV JSON не CSV файлын таңдаңыз немесе кесте ұяшықтарын қойыңыз. Жолда сұрақ, 2–4 нұсқа және жауап (A–D, 1–4 немесе нұсқа мәтіні).'
  ],
  chooseFile:['选择文件','Choose file','Выбрать файл','Вибрати файл','Файл таңдау'],
  paste:['粘贴题目表格','Paste questions','Вставить вопросы','Вставити запитання','Сұрақтарды қою'],
  sample:['下载 CSV 模板','Download CSV template','Скачать шаблон CSV','Завантажити шаблон CSV','CSV үлгісін жүктеу'],
  preview:['预览题目','Preview questions','Посмотреть вопросы','Переглянути запитання','Сұрақтарды қарау'],
  previewCount:['共 {n} 道题，预览前 {shown} 道','{n} questions · First {shown} shown','{n} вопросов · Показано {shown}','{n} запитань · Показано {shown}','{n} сұрақ · Алғашқы {shown}'],
  importedName:['导入题库','Imported bank','Импорт набора','Імпортований набір','Импортталған жинақ'],
  keep:['仅导入','Import only','Только импорт','Лише імпортувати','Тек импорттау'],
  use:['导入并启用','Import and use','Импортировать и включить','Імпортувати й увімкнути','Импорттау және қолдану'],
  badRow:['第 {line} 行无法导入。请检查题目、选项和答案。','Check the question, choices and answer on row {line}.',
   'Проверьте вопрос, варианты и ответ в строке {line}.','Перевірте запитання, варіанти й відповідь у рядку {line}.',
   '{line}-жолдағы сұрақты, нұсқаларды және жауапты тексеріңіз.'],
  capacity:['题库空间不足。全部题库合计最多 1000 题、6 套题库。','Not enough room. Keep up to 1000 questions across 6 banks.',
   'Недостаточно места. До 1000 вопросов в 6 наборах.','Бракує місця. До 1000 запитань у 6 наборах.','Орын жеткіліксіз. 6 жинақта барлығы 1000 сұраққа дейін.'],
  invalid:['请检查题目、选项和正确答案，名称与题目不能重复，也不能超出上限。','Check the question, choices and answer. Names and questions must be unique and within the limits.','Проверьте вопрос, варианты и ответ. Имена и вопросы должны быть уникальны и не превышать лимиты.','Перевірте запитання, варіанти та відповідь. Назви й запитання мають бути унікальними та в межах обмежень.','Сұрақты, нұсқаларды және жауапты тексеріңіз. Атаулар мен сұрақтар қайталанбауы және шектен аспауы керек.'],
  conflict:['另一台手机已修改题库。请重新载入，再编辑。','Another phone changed the banks. Reload before editing.','Другой телефон изменил наборы. Обновите страницу.','Інший телефон змінив набори. Оновіть сторінку.','Басқа телефон жинақты өзгертті. Қайта жүктеңіз.'],
  reload:['重新载入','Reload','Обновить','Оновити','Қайта жүктеу'],
  failed:['未能保存或读取电视题库，请检查连接后重试。','Could not access the TV bank. Check the connection and retry.','Не удалось открыть или сохранить набор. Проверьте соединение.','Не вдалося відкрити чи зберегти набір. Перевірте з’єднання.','Жинаққа қол жеткізу мүмкін болмады. Байланысты тексеріңіз.']
 };
 const pos = ['zh','en','ru','uk','kk'].indexOf(lang);
 const w = key => words[key][pos] || words[key][1];
 const msg = (key, params) => w(key).replace(/\{(\w+)\}/g, (_, k) => params[k]);
 const button = (label, action, primary = false) => {
  const node = el('button', 'halo-action' + (primary ? '' : ' secondary'), label);
  node.type = 'button'; node.onclick = action; return node;
 };
 const actions = (...items) => { const row = el('div','halo-actions'); row.append(...items); return row; };
 const note = value => el('p','halo-note',value);
 const panel = title => { const pane = el('div','halo-card pq-card'); if (title) pane.append(el('h2','',title)); return pane; };
 const selectBox = () => el('select','pq-select');
 const count = model => model.banks.reduce((sum, bank) => sum + (bank.questions?.length ?? bank.count), 0);
 const localCopy = () => JSON.parse(JSON.stringify(model));
 const cleanText = (value, limit) => typeof value === 'string' && value.trim().length > 0 &&
     value.trim().length <= limit && !/[\x00-\x1f\x7f]/.test(value.trim());
 let model = null, view = 0, page = 0, epoch = 0, busy = false, stale = false;
 const css = document.createElement('style');
 css.textContent = '.pq-card{padding-bottom:14px}.pq-card .pq-select,.pq-card .pq-input{width:100%;min-height:44px;margin:5px 0 10px;border:1px solid #ccd7e4;border-radius:10px;background:#fff;color:#17243c;padding:8px;font:inherit;box-sizing:border-box}.pq-card .pq-option{display:flex;align-items:center;gap:10px}.pq-option input[type=radio],.pq-switch input{width:22px;height:22px;flex-shrink:0}.pq-card .pq-switch{display:flex;align-items:center;gap:10px;padding:12px 0;font-weight:600}.pq-card .pq-item{display:block;text-align:start;width:100%;min-height:44px;padding:10px 0;border:0;border-bottom:1px solid #e5eaf0;background:none;color:#243854;font:inherit;overflow-wrap:anywhere}.pq-card label{color:#243854}.pq-card .halo-actions{flex-wrap:wrap}.pq-card textarea.pq-input{resize:vertical;min-height:118px}.pq-preview{margin:10px 0;padding-inline-start:24px;overflow-wrap:anywhere}.pq-preview li+li{margin-top:5px}';
 document.head.append(css);
 function close() { epoch++; model = null; view = 0; busy = false; stale = false; root.inert = false; root.removeAttribute('aria-busy'); root.replaceChildren(); }
 function gate() {
  const box = panel(H('parentQuiz'));
  box.append(note(pinSet() ? H('parentQuizHint') : H('needPin')));
  box.append(actions(button(H('authorize'), async () => {
   const visit = epoch;
   if (await authorize() && visit === epoch) load();
  }, true)));
  root.replaceChildren(box);
 }
 function rejected(data) {
  if (data.kidsLocked) { model = null; gate(); return true; }
  if (data.error === 'conflict') {
   stale = true; root.replaceChildren(note(w('conflict')),actions(button(w('reload'),load,true))); return true;
  }
  return false;
 }
 async function load() {
  const visit = ++epoch;
  model = null; busy = false; stale = false;
  if (!hasPin()) { gate(); return; }
  root.replaceChildren(note(H('loading')));
  try {
   const data = await api('api/kids/questions', {action:'list'});
   if (visit !== epoch || rejected(data)) return;
   if (!Array.isArray(data.banks) || !Number.isSafeInteger(data.revision)) throw new Error('read');
   model = data;
   await showBank(data.selected);
  } catch (error) {
   if (visit === epoch) root.replaceChildren(note(w('failed')), actions(button(w('reload'), load)));
  }
 }
 async function showBank(index) {
  const visit = ++epoch;
  const bank = model.banks[index];
  root.replaceChildren(note(H('loading')));
  try {
   if (bank && !bank.questions) {
    const data = await api('api/kids/questions', {action:'bank', index, revision:model.revision});
    if (visit !== epoch || rejected(data)) return;
    if (data.revision !== model.revision || !Array.isArray(data.questions) ||
        data.questions.length !== bank.count) throw new Error('read');
    bank.questions = data.questions;
   }
   for (const other of model.banks) if (other !== bank) delete other.questions;
   view = index; page = 0; draw();
  } catch (error) {
   if (visit === epoch) root.replaceChildren(note(w('failed')), actions(button(w('reload'),load)));
  }
 }
 async function save(next, index, operation='edit', targetPage=page) {
  if (busy || stale || !model) return;
  const visit = epoch; busy = true;
  root.setAttribute('aria-busy','true');
  root.inert = true;
  let fetchIndex = null;
  try {
   const body = {action:operation==='rename'?'edit':operation, revision:model.revision,
      enabled:next.enabled?'1':'0', selected:next.selected, index:operation==='remove'?view:index};
   if (body.action === 'edit') {
    const bank = next.banks[index];
    body.name = bank.name;
    if (operation !== 'rename') body.questions = JSON.stringify(bank.questions);
    bank.count = bank.questions.length;
   }
   const data = await api('api/kids/questions', body);
   if (visit !== epoch || rejected(data)) return;
   if (data.error || !Number.isSafeInteger(data.revision)) { toast(w(data.error==='invalid'?'invalid':'failed'),true); return; }
   next.revision = data.revision; model = next;
   if (operation === 'remove' || index !== view) fetchIndex = index;
   else { page = targetPage; draw(); }
  } catch (error) { if (visit === epoch) toast(w('failed'),true); }
  finally { if (visit === epoch) { busy = false; root.removeAttribute('aria-busy'); root.inert = false; } }
  if (fetchIndex !== null && visit === epoch) await showBank(fetchIndex);
 }
 function validBank(bank) {
  if (!bank || !cleanText(bank.name,20) || !Array.isArray(bank.questions) || bank.questions.length > MAX_QUESTIONS) return false;
  const prompts = new Set();
  return bank.questions.every(q => {
   if (!q || !cleanText(q.prompt,56) || prompts.has(q.prompt.trim()) || !Array.isArray(q.options) ||
       q.options.length < 2 || q.options.length > 4 || !q.options.every(s=>cleanText(s,18)) ||
       new Set(q.options.map(s=>s.trim())).size !== q.options.length || !Number.isInteger(q.answer) || q.answer < 0 || q.answer >= q.options.length) return false;
   prompts.add(q.prompt.trim()); return true;
  });
 }
 function alterBank(rename) {
  const prior = rename ? model.banks[view].name : '';
  const value = window.prompt(w('bankName'),prior);
  if (value === null) return;
  const name = value.trim();
  if (!cleanText(name,20) || model.banks.some((b,i) => b.name===name && (!rename || i!==view))) { toast(w('invalid'),true); return; }
  const next = localCopy();
  if (rename) next.banks[view].name = name;
  else next.banks.push({name,questions:[]});
  save(next,rename ? view : next.banks.length-1,rename?'rename':'edit',rename?page:0);
 }
 function exportBank() {
  const {name,questions}=model.banks[view], bank={name,questions};
  const url = URL.createObjectURL(new Blob([JSON.stringify({format:'halotv-parent-quiz-v1',bank},null,2)],{type:'application/json'}));
  const a = el('a'); a.href = url; a.download = 'HaloTV-' + bank.name.replace(/[^a-zA-Z0-9\u00a0-\uffff_-]/g,'_') + '.json';
  document.body.append(a); a.click(); a.remove(); setTimeout(()=>URL.revokeObjectURL(url),60000);
 }
 function tabularRows(source) {
  const raw = source.replace(/^\uFEFF/, '').replace(/\r\n?/g, '\n');
  const delimiter = raw.split('\n').find(line => line.trim())?.includes('\t') ? '\t' : ',';
  const rows = [];
  let cells = [], field = '', line = 1, start = 1, quoted = false, closed = false;
  function finishField() { cells.push(field.trim()); field = ''; closed = false; }
  function finishRow() {
   finishField();
   if (cells.some(Boolean)) rows.push({line:start,cells});
   cells = [];
  }
  for (let i=0;i<raw.length;i++) {
   const c = raw[i];
   if (quoted) {
    if (c === '"' && raw[i+1] === '"') { field += '"'; i++; }
    else if (c === '"') { quoted = false; closed = true; }
    else { field += c; if (c === '\n') line++; }
   } else if (c === delimiter) finishField();
   else if (c === '\n') { finishRow(); start = ++line; }
   else if (closed && c.trim()) throw {line:start};
   else if (c === '"' && !field.trim() && !closed) { field = ''; quoted = true; }
   else field += c;
  }
  if (quoted) throw {line:start};
  finishRow();
  return rows;
 }
 function parseImport(source, fileName, existing) {
  const raw = source.replace(/^\uFEFF/, '').trim();
  if (!raw || raw.length > MAX_IMPORT_BYTES) throw new Error('size');
  const seen = new Set(existing.map(q=>q.prompt));
  const result = {name:fileName || w('importedName'),questions:[],duplicates:0,invalid:0};
  function add(entry, line) {
   if (!validBank({name:'_',questions:[entry]})) {
    result.invalid++;
    if (!result.badLine) result.badLine=line;
    return;
   }
   const prompt = entry.prompt.trim();
   if (seen.has(prompt)) { result.duplicates++; return; }
   seen.add(prompt);
   result.questions.push({prompt,options:entry.options.map(option=>option.trim()),answer:entry.answer});
  }
  if (raw.startsWith('{') || raw.startsWith('[')) {
   const data = JSON.parse(raw);
   if (data.format && data.format !== 'halotv-parent-quiz-v1') throw new Error('format');
   const bank = data.bank || data;
   const questions = Array.isArray(bank) ? bank : bank.questions;
   if (!Array.isArray(questions) || !questions.length) throw new Error('json');
   if (typeof bank.name === 'string' && bank.name.trim()) result.name = bank.name.trim();
   questions.forEach((entry,i)=>add(entry,i+1));
  } else {
   const rows = tabularRows(source);
   if (rows.length && /^(题目|问题|question|prompt|вопрос|запитання|сұрақ)$/i.test(rows[0].cells[0]) &&
       /^(答案|正确答案|answer|ответ|відповідь|жауап)$/i.test(rows[0].cells[rows[0].cells.length-1])) rows.shift();
   if (!rows.length) throw new Error('empty');
   for (const {line,cells} of rows) {
    if (cells.length < 4 || cells.length > 6) { add(null,line); continue; }
    const prompt = cells[0], options = cells.slice(1,-1), correct = cells[cells.length-1];
    while (options.length && !options[options.length-1]) options.pop();
    const label = correct.normalize('NFKC').toUpperCase();
    const answer = /^[A-D]$/.test(label) ? 'ABCD'.indexOf(label)
        : /^[1-4]$/.test(label) ? Number(label)-1 : options.indexOf(correct);
    add({prompt,options,answer},line);
   }
  }
  return result;
 }
 function uniqueImportName(value) {
  const base = value.replace(/[\x00-\x1f\x7f]/g,'').slice(0,20).trim() || w('importedName');
  let name = base, n = 2;
  while (model.banks.some(b=>b.name===name)) {
   const suffix = ' (' + n++ + ')';
   name = base.slice(0,20-suffix.length).trimEnd() + suffix;
  }
  return name;
 }
 function downloadTemplate() {
  const sample = lang==='zh'
      ? '题目,选项A,选项B,选项C,选项D,答案\r\n2 + 3 等于几？,4,5,6,,B\r\n'
      : 'Question,Option A,Option B,Option C,Option D,Answer\r\nWhat is 2 + 3?,4,5,6,,B\r\n';
  const url = URL.createObjectURL(new Blob(['\uFEFF',sample],{type:'text/csv;charset=utf-8'}));
  const a = el('a'); a.href=url; a.download='HaloTV-quiz-template.csv';
  document.body.append(a); a.click(); a.remove(); setTimeout(()=>URL.revokeObjectURL(url),60000);
 }
 function openImport() {
  const visit = epoch;
  const box = panel(w('import'));
  const file = el('input'); file.type='file'; file.accept='.json,.csv,.tsv,.txt,application/json,text/csv,text/tab-separated-values,text/plain'; file.hidden=true;
  const pasteLabel = el('label','',w('paste')), paste = el('textarea','pq-input'); paste.rows=4;
  pasteLabel.append(paste);
  const status = el('div'); status.setAttribute('aria-live','polite');
  const preview = el('div');
  let fileRead = 0, sourceName = '';
  const target=selectBox();
  target.setAttribute('aria-label',w('banks'));
  const current=model.banks[view];
  function destination(value, title) {
   const opt=el('option','',title); opt.value=value; target.append(opt);
  }
  if (model.banks.length < MAX_BANKS) destination('new',w('addBank'));
  if (current) destination('append',msg('append',{name:current.name}));
  target.onchange=()=>{fileRead++; if(paste.value.trim())inspect(paste.value, sourceName);};
  function inspect(text, name = '') {
   preview.replaceChildren();
   status.replaceChildren();
   try {
    const append=target.value==='append';
    const bank=parseImport(text,name,append?current.questions:[]);
    const overflow=Math.max(0,count(model)+bank.questions.length-MAX_QUESTIONS);
    status.append(note(msg('summary',{added:bank.questions.length-overflow,duplicates:bank.duplicates,invalid:bank.invalid,overflow})));
    if (bank.badLine) status.append(note(msg('badRow',{line:bank.badLine})));
    if (overflow || (!append && model.banks.length>=MAX_BANKS)) { status.append(note(w('capacity'))); return; }
    if (!bank.questions.length) return;
    if (bank.duplicates || bank.invalid) status.append(note(w('skip')));
    const label = el('label','',w('bankName')), input = el('input','pq-input');
    input.maxLength=20; input.value=uniqueImportName(bank.name); label.append(input);
    if (!append) preview.append(label);
    const samples = bank.questions.slice(0,3), list = el('ol','pq-preview');
    for (const q of samples) list.append(el('li','',q.prompt + ' · ' + w('correct') + ' ' + q.options[q.answer]));
    function commit(enable) {
     if (!hasPin()) { model=null; gate(); return; }
     const next = localCopy();
     const index = append?view:next.banks.length;
     if (append) next.banks[index].questions.push(...bank.questions);
     else {
      const chosen=input.value.trim();
      if (!cleanText(chosen,20) || model.banks.some(value=>value.name===chosen)) {toast(w('invalid'),true);return;}
      next.banks.push({name:chosen,questions:bank.questions});
     }
     if (enable) { next.enabled = true; next.selected = index; }
     save(next,index,'edit',append?Math.floor(current.questions.length/PAGE_SIZE):0);
    }
    preview.append(note(msg('previewCount',{n:bank.questions.length,shown:samples.length})),list,
        actions(button(w('keep'),()=>commit(false)),button(w('use'),()=>commit(true),true)));
   } catch (error) {
    status.append(note(msg('summary',{added:0,duplicates:0,invalid:1,overflow:0})),
        note(error.line ? msg('badRow',{line:error.line}) : w('invalid')));
   }
  }
  paste.oninput=()=>{sourceName='';fileRead++; preview.replaceChildren(); status.replaceChildren();};
  file.onchange=async()=>{
   const selected = file.files[0]; file.value='';
   if (!selected) return;
   const request = ++fileRead;
   const active = ()=>visit===epoch && request===fileRead && box.isConnected && model;
   try {
    if (selected.size > MAX_IMPORT_BYTES) throw new Error('size');
    const text = await new Promise((ok,fail)=>{const reader=new FileReader();reader.onload=()=>ok(reader.result);reader.onerror=fail;reader.readAsText(selected);});
    if (active()) { paste.value = text; sourceName=selected.name.replace(/\.[^.]+$/,''); inspect(text,sourceName); }
   } catch (error) { if(active()) {preview.replaceChildren();status.replaceChildren(note(w('invalid')));} }
  };
  box.append(note(w('importHelp')),actions(button(w('chooseFile'),()=>file.click(),true),button(w('sample'),downloadTemplate)),
      file,target,pasteLabel,actions(button(w('preview'),()=>{fileRead++;inspect(paste.value,sourceName);}),button(t('cancel'),draw)),
      status,preview);
  root.replaceChildren(box);
 }
 function edit(index) {
  const b = model.banks[view], q = b.questions[index];
  const box = panel(w(q?'edit':'newQ')), form = el('form');
  const label = el('label','',w('prompt')), prompt = el('input','pq-input');
  prompt.maxLength=56; prompt.required=true; prompt.value=q?q.prompt:''; label.append(prompt);
  form.append(label, note(w('choices')));
  const options = [], radios = [];
  for (let i=0;i<4;i++) {
   const row = el('div','pq-option'), radio = el('input'), input = el('input','pq-input');
   radio.type='radio'; radio.name='answer'; radio.checked=q ? q.answer===i : i===0;
   radio.setAttribute('aria-label',w('correct')+' '+(i+1)); input.maxLength=18;
   input.placeholder=w('option')+' '+(i+1); input.setAttribute('aria-label',input.placeholder); input.value=q?.options[i]||'';
   row.append(radio,input); form.append(row); options.push(input); radios.push(radio);
  }
  const submit = button(w('save'),null,true); submit.type='submit'; form.append(actions(submit,button(t('cancel'),draw)));
  form.onsubmit=e=>{
   e.preventDefault();
   const entries = options.map((input,i)=>({text:input.value.trim(),correct:radios[i].checked})).filter(o=>o.text);
   const entry={prompt:prompt.value.trim(),options:entries.map(o=>o.text),answer:entries.findIndex(o=>o.correct)};
   const next=localCopy(), bank=next.banks[view];
   if (q) bank.questions[index]=entry; else bank.questions.push(entry);
   if(!validBank(bank) || count(next)>MAX_QUESTIONS){toast(w('invalid'),true);return;}
   save(next,view,'edit',q?page:Math.floor((bank.questions.length-1)/PAGE_SIZE));
  };
  if(q) form.append(actions(button(w('remove'),()=>{
   if(!window.confirm(msg('removeAsk',{name:q.prompt})))return;
   const next=localCopy();next.banks[view].questions.splice(index,1);
   if(next.selected===view && !next.banks[view].questions.length)next.enabled=false;
   save(next,view);
  })));
  box.append(form); root.replaceChildren(box); prompt.focus();
 }
 function draw() {
  const box=panel(w('banks'));
  if(Number.isSafeInteger(model.builtinQuestions))box.append(note(msg('builtinCount',{n:model.builtinQuestions})));
  box.append(note(w('intro')),note(msg('count',{n:count(model)})));
  const add=button(w('addBank'),()=>alterBank(false)), imp=button(w('import'),openImport,true);
  add.disabled=model.banks.length>=MAX_BANKS;
  if (!model.banks.length) {box.append(note(w('noBank')),actions(add,imp));root.replaceChildren(box);return;}
  const pick=selectBox(); pick.setAttribute('aria-label',w('banks'));
  for (const [i,b] of model.banks.entries()) {
   const opt=el('option','',b.name+(model.enabled && model.selected===i?' · '+w('active'):''));opt.value=String(i);pick.append(opt);
  }
  pick.value=String(view);pick.onchange=()=>showBank(Number(pick.value));
  box.append(pick,actions(add,imp));
  const bank=model.banks[view], contents=panel(bank.name);
  const label=el('label','pq-switch'), toggle=el('input'); toggle.type='checkbox'; toggle.checked=model.enabled && model.selected===view;
  toggle.disabled=!bank.questions.length; toggle.onchange=async()=>{
   const next=localCopy(); next.enabled=toggle.checked; next.selected=view;
   await save(next,view,'select');
   if (toggle.isConnected && model) toggle.checked=model.enabled && model.selected===view;
  };
  label.append(toggle,el('span','',w('choose')));contents.append(label);
  if(!bank.questions.length)contents.append(note(w('empty')));
  const pages=Math.max(1,Math.ceil(bank.questions.length/PAGE_SIZE));
  page=Math.max(0,Math.min(page,pages-1));
  const start=page*PAGE_SIZE;
  if (pages>1) {
   const prev=button(w('previous'),()=>{page--;draw();}), more=button(w('next'),()=>{page++;draw();});
   prev.disabled=page===0; more.disabled=page===pages-1;
   const jump=selectBox(); jump.setAttribute('aria-label',msg('page',{n:page+1,total:pages}));
   for(let i=0;i<pages;i++){
    const opt=el('option','',msg('page',{n:i+1,total:pages}));
    opt.value=String(i);jump.append(opt);
   }
   jump.value=String(page);
   jump.onchange=()=>{page=Number(jump.value);draw();};
   contents.append(jump,actions(prev,more));
  }
  for(let i=start;i<Math.min(start+PAGE_SIZE,bank.questions.length);i++){
   const row=button((i+1)+'. '+bank.questions[i].prompt,()=>edit(i));row.className='pq-item';contents.append(row);
  }
  const plus=button(w('newQ'),()=>edit(-1),true);plus.disabled=count(model)>=MAX_QUESTIONS;
  const remove=button(w('remove'),()=>{
   if(!window.confirm(msg('removeAsk',{name:bank.name})))return;
   const next=localCopy();next.banks.splice(view,1);
   if(next.selected===view){next.enabled=false;next.selected=0;}
   else if(next.selected>view)next.selected--;
   save(next,Math.min(view,Math.max(0,next.banks.length-1)),'remove');
  });
  contents.append(actions(plus,button(w('rename'),()=>alterBank(true)),button(w('export'),exportBank),remove));
  root.replaceChildren(box,contents);
 }
 return {open:load,close};
};
