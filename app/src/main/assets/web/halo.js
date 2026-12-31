/* HaloTV additions share the legacy upload/arrangement engine and TV preferences. No framework. */
(() => {
'use strict';
const labels = {
 weatherBlurb:["所有神奇壁纸跟随当地天气，关闭桌面天气文字后仍然生效。", "All magic wallpapers follow local weather, even with the weather text hidden.", "Погода на всех волшебных обоях обновляется даже при скрытом виджете.", "Погода на всіх чарівних шпалерах оновлюється навіть із прихованим віджетом.", "Ауа райы мәтіні жасырылса да барлық сиқырлы тұсқағаз жергілікті ауа райына бейімделеді."],

 island:['桌面灵动岛','Desktop island'],
 dockCount:['底板应用数量','Apps in the Dock'],
 shortcutSlots:['桌面快捷栏（按选择顺序，最多 3 个）','Home shortcuts (in selection order, up to 3)'],
 islandEnabled:['开启桌面灵动岛','Enable desktop island'], islandMusic:['后台播放的音乐','Background music'],
 islandPackages:['音乐来源软件（可多选）','Music apps (multiple selection)'],
 stage:['年龄或年级','Age or grade'], subject:['题目类型','Question type'], pick:['请选择','Select'],
 dashboard:['管理首页','Overview'], apps:['应用管理','Apps'], desktop:['桌面外观','Appearance'], clock:['时间与天气','Time and weather'], wallpapers:['壁纸屏保','Wallpaper & saver'], family:['儿童长辈','Family modes'], about:['关于','About'],
 intro:['把大屏，调成你喜欢的样子。','Make the big screen yours.'], local:['本地连接 · 设置直接同步到电视','Local connection · Changes sync to your TV'],
 introSub:['管理桌面、上传照片与视频，更换图标。手机与电视需在同一网络，无需注册账号。','Arrange apps, upload photos and videos, and personalize your TV. Stay on the same network; no account required.'],
 appHint:['整理顺序、替换图标与名称','Reorder apps, change icons and names'], layout:['桌面布局','Home layout'], single:['单排','Single row'], columns:['每排应用','Apps per row'], doubleRow:['双排显示','Two rows','Два ряда','Два ряди','Екі қатар'], peek:['第二排预览','Second row preview','Просмотр второго ряда','Перегляд другого ряду','Екінші қатарды көрсету'], names:['显示全部应用名称','Show all app names'], plate:['底板','Dock background'], frosted:['磨砂效果','Frosted glass'], liquid:['通透效果','Liquid glass'], none:['不显示','None'], focus:['焦点样式','Focus style'], contrast:['高对比度','High contrast'], standard:['标准样式','Standard style','Стандартный стиль','Стандартний стиль','Стандартты стиль'], slide:['通透玻璃','Clear glass','Прозрачное стекло','Прозоре скло','Мөлдір әйнек'], color:['桌面文字颜色','Desktop text color'], white:['白色','White'], gray:['深灰','Dark gray'], black:['黑色','Black'], left:['左边','Left'], right:['右边','Right'], leftCorner:['左边','Left','Слева','Ліворуч','Сол жақ'], corner:['右上角','Top right'], visibility:['设置图标显示','Settings icon visibility'], always:['常驻','Always visible'], fade:['淡出','Fade out'], hidden:['隐藏','Hidden'],
 clockPosition:['时钟栏位置','Clock bar position'], center:['居中','Center'], statusbar:['放入状态栏','Status bar'], clockSize:['时钟栏大小','Clock bar size'], normal:['默认','Default'], large:['大','Large'], bold:['加大加粗','Extra large & bold'], format:['桌面时间制','Home time format'], h24:['24 小时','24-hour'], h12:['12 小时','12-hour'], lunar:['农历日期','Lunar date'],
 saver:['屏保设置','Screensaver settings'], saverStart:['无操作后开始','Start after inactivity'], never:['从不','Never'], min:['分钟','minutes'], flipFormat:['翻页时钟时间制','Flip clock time format'], seconds:['翻页时钟显示秒钟','Show flip clock seconds'], backSaver:['返回键开始屏保','Back key starts screensaver'], mute:['动态壁纸静音','Mute video wallpaper'], fit:['视频完整显示（关闭则填满）','Fit video (off: fill screen)'], motion:['桌面视频持续播放','Keep home video playing'], saverCaption:['显示素材名称','Show media title'], saverClock:['视频 / 照片屏保显示时钟','Show clock over photo/video saver'], quality:['在线视频画质','Online video quality'], auto:['自动','Auto'],
 effects:['性能模式','Performance mode'], smooth:['流畅优先','Smoothness'], balanced:['智能调节','Adaptive'], visual:['效果优先','Visual quality'], sound:['按键声音','Navigation sounds'], tv:['系统原声','System sound','Системный звук','Системний звук','Жүйе дыбысы'],
 toneMix:["精选混搭", "Mix", "Подборка", "Добірка", "Жинақ"],
 toneAir:["空灵按钮", "Air", "Воздух", "Повітря", "Самал"],
 toneWave:["波动点击", "Wave", "Волна", "Хвиля", "Толқын"],
 tonePulse:["提示", "Pulse", "Импульс", "Імпульс", "Серпін"],
 toneChime:["消息弹出", "Chime", "Звон", "Дзвін", "Қоңырау"],
 toneDrop:["弹出", "Drop", "Капля", "Крапля", "Тамшы"],
 toneBloom:["界面呈现", "Bloom", "Цветение", "Цвітіння", "Гүлдеу"],
 toneBounce:["动感按钮", "Bounce", "Отскок", "Відскок", "Серпіліс"],
 crystal:['水晶','Crystal','Хрусталь','Кришталь','Хрусталь'], playAlways:['持续播放','Always play','Всегда','Завжди','Әрқашан'], playStill:['静止后播放','Play when idle','В простое','У спокої','Бос тұрғанда ойнату'], silent:['静音','Silent','Без звука','Без звуку','Дыбыссыз'], off:['关闭','Off'], diagnostics:['诊断与反馈','Diagnostics & feedback'],
 saved:['已同步到电视','Saved on TV'], failed:['未能保存，请检查连接或家长密码','Could not save. Check your connection or parental PIN.'], loading:['正在加载…','Loading…'], retry:['加载失败，点击重试','Could not load. Try again.'], connected:['电视已连接','TV connected'], offline:['连接中断，正在重试','Disconnected; retrying'],
 authorize:['验证家长密码','Verify parental PIN'], needPin:['请先在电视端设置家长密码，再通过此处验证。密码仅用于当前网页会话，不会保存到浏览器。','Set a parental PIN on TV first. It is held only in this page session, never in browser storage.'], pinPrompt:['请输入家长密码（方向密码使用 U / D / L / R）','Enter parental PIN (direction PIN: U / D / L / R)'],
 kids:['儿童模式','Kids mode'], elders:['长辈模式','Elders mode'], weekdays:['工作日每天（分钟，0 为不限）','Weekday daily limit (minutes; 0: unlimited)'], weekends:['周末每天（分钟，0 为不限）','Weekend daily limit (minutes; 0: unlimited)'], end:['最晚观看时间（空白为不限）','Latest viewing time (empty: unlimited)'], reminder:['休息提示间隔（分钟，0 为关闭）','Rest reminder interval (minutes; 0: off)'], allowed:['仅显示勾选的应用','Show only selected apps'], familyNote:['两个模式的应用名单分别保存。儿童模式退出需验证家长密码。长辈模式进出可直接操作，可设置休息提醒。','Each mode keeps its own app list. Leaving Kids mode requires the parental PIN. Elders mode can be entered and left directly and supports rest reminders.'], saveRules:['保存此模式设置','Save mode settings'], enter:['进入此模式','Enter mode'], leave:['退出当前模式','Leave current mode'], active:['正在使用','Active'], inactive:['未启用','Inactive'],
 onlineImages:['必应壁纸图库','Bing wallpaper library'], onlineVideos:['在线视频图库','Online video library'], browse:['浏览图库','Browse library'], prev:['上一页','Previous'], next:['下一页','Next'], preview:['高清预览','HD preview'], apply:['设置为壁纸','Set wallpaper'], useVideo:['设为动态壁纸','Set video wallpaper'], all:['全部','All'], noItems:['暂无内容','No items'], rotation:['自动切换','Auto rotation'], daily:['每日自动切换','Daily'], onHome:['回到桌面切换','On return home'], custom:['自定义分钟数','Custom minutes'], confirm:['应用','Apply'],
 bingNotice:['图片来自 Bing，归档由 YanGN 提供；版权归各图片权利人所有。在线设置仅使用可替换缓存，不保存到本地照片。','Images from Bing; archive by YanGN. Rights belong to their respective owners. Cache mode keeps only the current working image.'], videoNotice:['视频来自 Apple；缩略图目录参考 Aerial Views。版权归各权利人所有；在线播放需要网络。','Videos from Apple; thumbnail catalog references Aerial Views. All rights remain with their owners. Streaming requires a connection.'],
 privacy:['该页面只在局域网内工作。请勿公开二维码或包含访问口令的地址。','This page works on your local network. Do not share its QR code or token URL publicly.'], attribution:['基于 Aerial 开源项目二次开发，由 Null_ 整理和发布。','Based on the open-source Aerial project; maintained and published by Null_.'], free:['Halo TV 完全免费下载与使用。其他渠道收取的费用并非作者收取；自愿打赏不影响任何功能使用。','Halo TV is free to download and use. Third-party charges are not collected by its author. Donations are optional.']
};
// Keep the page's five-language table convention; untranslated additions fall back to English.
Object.entries(labels).forEach(([key,pair])=>{const k='halo_'+key;KEYS.push(k);for(const l of LANGS){const value=l==='zh'?pair[0]:pair[1];TEXTS[l].push(value);I18N[l][k]=value;}});
const H=key=>t('halo_'+key);

const extraLabels={
 onlineVideo:['在线视频','Online videos'],apps:['应用与图标','Apps & icons'],family:['儿童与长辈','Kids & elders'],mobile:['手机管理中心','Phone management'],deviceConnected:['已连接','Connected'],deviceOffline:['未连接','Offline'],myDesktop:['我的桌面','My desktop'],manageTv:['管理电视','Manage TV'],personalize:['桌面与时钟','Desktop & clock'],personalizeHint:['布局、时间与天气','Layout, clock & weather'],wallpapersHint:['静态、动态与屏保','Photos, videos & screensavers'],appsHint:['排序、名称与图标','Order, names & icons'],familyHint:['为家人设置专属桌面','A personal home for your family'],donate:['打赏作者','Support the author'],back:['返回','Back'],static:['静态壁纸','Photo wallpaper'],live:['动态壁纸','Video wallpaper'],localPhotos:['本地照片','Local photos'],localVideos:['本地视频','Local videos'],saverChoice:['屏保选择','Screensaver'],addPhotos:['上传照片','Upload photos'],addVideo:['上传视频','Upload videos'],wallpaperPreview:['当前壁纸预览','Current wallpaper preview'],desktopPreview:['电视桌面画面','TV home still'],previewHint:['回到电视首页后，点击图片可刷新桌面画面。','Return to the TV home screen and tap to refresh its still.'],refreshPreview:['刷新桌面预览','Refresh desktop preview'],donateTitle:['谢谢你的支持','Thank you for your support'],donateText:['Halo TV 完全免费。喜欢的话，可以请作者喝杯咖啡。','Halo TV is free. If you enjoy it, you can buy the author a coffee.'],optional:['自愿支持，金额随心，不影响任何功能使用。','Support is optional and never affects access to any feature.'],gallerySource:['内容来源与版权','Sources & copyright'],verify:['验证','Verify'],up:['上','Up'],down:['下','Down'],directionLeft:['左','Left'],directionRight:['右','Right'],rulesHint:['使用说明','How it works'],weatherCity:['天气城市','Weather location'],returnHome:['返回首页','Back to overview'],languageLabel:['语言','Language'],savedHint:['选择后自动保存到电视','Selections save automatically on TV']
};
for(const[key,pair]of Object.entries(extraLabels)){const k='halo_'+key;KEYS.push(k);for(const l of LANGS){const value=l==='zh'?pair[0]:pair[1];TEXTS[l].push(value);I18N[l][k]=value;}}
const updateLabels = {
 clockMaterial:["文字质感", "Text finish", "Стиль текста", "Стиль тексту", "Мәтін стилі"],
 materialGlass:["玻璃", "Glass", "Стекло", "Скло", "Шыны"],
 materialFrosted:["磨砂", "Frosted", "Матовое", "Матове", "Күңгірт"],
 tvTab:["电视", "TV", "ТВ", "ТБ", "ТД"],
 appTab:["应用", "Apps", "Программы", "Програми", "Қолданбалар"],
 wallTab:["壁纸", "Wallpaper", "Обои", "Шпалери", "Тұсқағаз"],
 familyTab:["家庭", "Family", "Семья", "Родина", "Отбасы"],
 stillTab:["静态壁纸", "Photos", "Фото", "Фото", "Фото"],
 magicTab:["神奇壁纸", "Magic", "Магия", "Магія", "Сиқырлы"],
 movieTab:["动态壁纸", "Videos", "Видео", "Відео", "Бейне"],
 uploadShort:["上传", "Upload", "Загрузить", "Завантажити", "Жүктеу"],
 uploadTitle:["上传照片与视频", "Photos & videos", "Фото и видео", "Фото й відео", "Фото мен бейне"],
 quickTitle:["常用功能", "Quick actions", "Быстрые действия", "Швидкі дії", "Жиі қолданылатын"],
 deskTitle:["桌面设置", "Home settings", "Главный экран", "Головний екран", "Басты экран"],
 dockLook:["图标与底栏", "Icons & Dock", "Значки и панель", "Іконки й панель", "Белгішелер мен панель"],
 appsTitle:["应用排序", "App order", "Приложения", "Застосунки", "Қолданбалар"],
 chooseMedia:["从手机选择照片或视频", "Choose photos or videos", "Выберите фото или видео", "Виберіть фото чи відео", "Фото не бейне таңдаңыз"],
 localOnly:["确认上传后才会发送到电视", "Only sent when you tap Upload", "Отправка после подтверждения", "Надсилання після підтвердження", "Тек растаудан кейін жіберіледі"],
 todayTitle:["今日已看", "Watched today", "Сегодня", "Сьогодні", "Бүгін"],
 limitTitle:["今日限时", "Daily limit", "Лимит", "Ліміт", "Күндік шектеу"],

 onlineVideoOff:['要用视频作桌面背景，请先在电视的「壁纸与屏保 → 动态壁纸」阅读提示，15 秒后确认开启。视频屏保可单独使用。','To use video wallpaper, open Wallpaper & Screensaver → Video wallpaper on TV. Read the notice and confirm after 15 seconds. Screensavers work independently.','Включите видеообои в настройках обоев на ТВ, подтвердив через 15 с. Заставка работает отдельно.','Увімкніть відеошпалери в налаштуваннях ТВ, підтвердивши через 15 с. Заставка працює окремо.','Теледидарда бейне тұсқағазды қосып, 15 с кейін растаңыз. Экран сақтағыш бөлек істейді.'],
 filterApps:["限制打开未选应用", "Limit unselected apps", "Блокировать невыбранные приложения", "Блокувати невибрані програми", "Таңдалмаған қолданбаларды шектеу"],
 filterOn:["开启", "On", "Вкл.", "Увімк.", "Қосу"],
 filterOff:["关闭", "Off", "Выкл.", "Вимк.", "Өшіру"],
 desktop_weight: ["字体粗细", "Font weight", "Толщина шрифта", "Товщина шрифту", "Қаріп қалыңдығы"],
 desktop_bold: ["粗体", "Bold", "Жирный", "Жирний", "Қалың"],
 desktop_light: ["细体", "Lighter", "Облегчённый", "Полегшений", "Жіңішке"],
 desktop_extra_large: ["加大", "Extra large", "Очень крупный", "Дуже великий", "Өте үлкен"],
 saver_sound: ["屏保声音", "Screensaver sound", "Звук заставки", "Звук заставки", "Экран сақтағыш дыбысы"],
 flipDim:["翻页时钟低亮文字", "Dim flip clock digits", "Приглушить цифры часов", "Приглушити цифри годинника", "Сағат сандарын күңгірттеу"],
 localOrder:["本地视频轮播顺序", "Local video order", "Порядок локальных видео", "Порядок локальних відео", "Жергілікті бейнелер реті"],
 filenameOrder:["按文件名", "File name", "По имени файла", "За назвою файла", "Файл атауы бойынша"],
 defaultOrder:["默认顺序", "Default order", "По умолчанию", "Типовий порядок", "Әдепкі рет"],
 randomOrder:["随机顺序","Shuffle","Случайный порядок","Випадковий порядок","Кездейсоқ рет"],
 saverDuration:["每项播放时长（秒）", "Duration per item (seconds)", "Длительность показа (сек.)", "Тривалість показу (с)", "Көрсету ұзақтығы (сек.)"],
 playToEnd:["播放到结束", "Play to the end", "До конца видео", "До кінця відео", "Соңына дейін ойнату"],
 fixedDuration:["定时切换", "Use a timer", "По таймеру", "За таймером", "Таймер бойынша"],
 saverMode:["播放方式", "Playback mode", "Воспроизведение", "Відтворення", "Ойнату режимі"],
 saverAll:["全部轮播", "Play all", "Все файлы", "Усі файли", "Барлығын ойнату"],
 saverSubset:["指定部分", "Selected items", "Выбранные файлы", "Вибрані файли", "Таңдаулылар"],
 localVideoTime:["本地视频切换时间", "Local video rotation", "Смена локальных видео", "Зміна локальних відео", "Жергілікті бейнелерді ауыстыру"],
 localPhotoTime:["本地照片切换时间", "Local photo rotation", "Смена локальных фото", "Зміна локальних фото", "Жергілікті фотоларды ауыстыру"],

 netRate: ['实时网速','Network speed','Скорость сети','Швидкість мережі','Желі жылдамдығы'],
 avatarLeft: ['左侧','Left','Слева','Ліворуч','Сол жақ'],
 capacity: ['运存信息','RAM information','Данные ОЗУ','Дані ОЗП','Жедел жад ақпараты'],
 capacityHint: ['详细显示在天气下方列出剩余运存和存储，简洁显示在右上角显示剩余运存。','Show available RAM and storage below the weather, or display a compact RAM pill in the top-right corner.','Под погодой можно показать свободную ОЗУ и хранилище, а в правом верхнем углу — краткий показатель ОЗУ.','Під погодою можна показати вільну ОЗП і сховище, а в правому верхньому куті — стислий показник ОЗП.','Бос жедел жад пен сақтау орнын ауа райының астында немесе бос жедел жадты жоғарғы оң жақта ықшам түрде көрсетеді.'],
 capacityOff: ['关闭显示','Hide','Скрыть','Приховати','Жасыру'],
 statusLeft: ['左边','Left','Слева','Ліворуч','Сол жақта'],
 remote: ['焦点、按键与性能', 'Focus, buttons & effects', 'Фокус, пульт и эффекты', 'Фокус, пульт і ефекти', 'Фокус, пульт және әсерлер'],
 desktopLocked: ['桌面已锁定，请在电视上解锁后再修改。','Unlock the desktop on the TV before making changes.','Разблокируйте рабочий стол на ТВ.','Розблокуйте робочий стіл на ТБ.','ТД-да жұмыс үстелінің құлпын ашыңыз.'],
 desktopLockOff: ['关闭','Off','Выкл.','Вимк.','Өшіру'],
 desktopLockOn: ['开启','On','Вкл.','Увімк.','Қосу'],
 desktopLock: ['锁定桌面','Lock desktop','Заблокировать экран','Заблокувати екран','Жұмыс үстелін құлыптау'],
 followApp: ['跟随软件','Follow App','Цвет приложения','Колір застосунку','Қолданба түсі'],
 mainWallpaper: ['使用普通桌面壁纸','Use Home wallpaper','Обои главного экрана','Шпалери головного екрана','Басты экран тұсқағазы'],
 sessionAction: ['到达单次时长后', 'At the session limit', 'По истечении сеанса', 'Після завершення сеансу', 'Көру уақыты біткенде'],
 sessionQuiz: ['答题续看', 'Take a quiz', 'Ответить на вопросы', 'Відповісти на запитання', 'Сұрақтарға жауап беру'],
 sessionRest: ['强制休息', 'Take a break', 'Сделать перерыв', 'Зробити перерву', 'Үзіліс жасау'],
 quizDailyLimit: ['每日答题续看次数', 'Daily quiz renewals', 'Продления за ответы в день', 'Продовження за відповіді на день', 'Жауап беріп көруді жалғастырудың күндік саны'],
 quizLimitUsed: ['今天的答题续看次数已用完', 'Today’s quiz renewals have been used up', 'Продления за ответы на сегодня исчерпаны', 'Продовження за відповіді на сьогодні вичерпано', 'Бүгін жауап беріп көруді жалғастыру мүмкіндіктері таусылды'],
 every: ['首次答题前可看多久（分钟，0 为关闭）', 'Viewing before first quiz (minutes; 0 to disable)', 'Просмотр до первого теста (минуты; 0 — выкл.)', 'Перегляд до першого тесту (хвилини; 0 — вимк.)', 'Алғашқы тестке дейінгі көру уақыты (минут, 0 — өшіру)'],
 reward: ['答题通过后续看（分钟）', 'Viewing after passing (minutes)', 'Просмотр после успешного теста (минуты)', 'Перегляд після успішного тесту (хвилини)', 'Тесттен өткеннен кейінгі көру уақыты (минут)'],
 quizQuestionCount: ['每轮出几道题', 'Questions per quiz', 'Вопросов в тесте', 'Запитань у тесті', 'Бір тесттегі сұрақтар саны'],
 quizPassCount: ['答对几道才过关', 'Correct answers to pass', 'Верных ответов для прохождения', 'Правильних відповідей для проходження', 'Өту үшін қажет дұрыс жауаптар саны'],
 quizRulesHelp: ['答题通过才扣一次续看机会，答错可重试。到每日观看上限或停看时间，以先到的为准。', 'An unsuccessful quiz can be retried for free. Passing uses one renewal. Viewing stops at the daily limit or the end of the viewing window, whichever comes first.', 'Неудачную попытку можно повторить. Успешный тест использует одно продление. Просмотр завершится при достижении дневного лимита или времени окончания — в зависимости от того, что наступит раньше.', 'Невдалу спробу можна повторити. Успішний тест використовує одне продовження. Перегляд завершиться за денним лімітом або часом завершення, залежно від того, що настане раніше.', 'Сәтсіз тестті қайта тапсыруға болады. Өткен тест бір жалғастыру мүмкіндігін жұмсайды. Күндік шек немесе көрудің аяқталу уақыты қайсысы бұрын келсе, көру сол кезде тоқтайды.'],
 sessionMinutes: ['单次观看时长（分钟，0 为关闭）', 'Session limit (minutes, 0 to disable)', 'Сеанс (минуты, 0 — выкл.)', 'Сеанс (хвилини, 0 — вимк.)', 'Көру ұзақтығы (минут, 0 — өшіру)'],
 restMinutes: ['休息间隔（分钟，0 为关闭）', 'Break length (minutes, 0 to disable)', 'Перерыв (минуты, 0 — выкл.)', 'Перерва (хвилини, 0 — вимк.)', 'Үзіліс ұзақтығы (минут, 0 — өшіру)'],
 voiceImport:['导入语音包','Import voice pack','Импорт озвучки','Імпорт озвучення','Дауыс жинағын импорттау'],
 voiceHelp:['仅支持启蒙和幼儿，请分别导入对应的 .bin 文件','Import separate .bin files for Intro and Preschool only','Файлы .bin только для начального и дошкольного уровней','Файли .bin лише для початкового й дошкільного рівнів','Бастауыш және балабақша деңгейлеріне арналған .bin файлдары ғана'],
 voiceLimit:['每次选择一个匹配本版本的 .bin 语音包，最大 25 MiB。','Choose one .bin voice pack for this version, up to 25 MiB.','Выберите один файл .bin для этой версии до 25 МиБ.','Виберіть один файл .bin для цієї версії до 25 МіБ.','Осы нұсқа үшін бір .bin файлын таңдаңыз, шегі 25 МиБ.'],
 voiceChoose:['选择语音包','Choose voice pack','Выбрать файл','Вибрати файл','Файлды таңдау'],
 voiceInvalid:['导入失败，请检查语音包版本、文件完整性和电视剩余空间。','Import failed. Check the pack version, file integrity and free space on the TV.','Ошибка импорта. Проверьте версию, целостность файла и место на ТВ.','Імпорт не вдався. Перевірте версію, цілісність файлу й місце на ТВ.','Импорт сәтсіз аяқталды. Нұсқаны, файлды және теледидардағы бос орынды тексеріңіз.'],
 voiceBusy:['正在导入其他语音包，请稍后再试。','Another voice pack is being imported. Try again shortly.','Дождитесь окончания другого импорта.','Дочекайтеся завершення іншого імпорту.','Басқа жинақтың импорты аяқталғанша күтіңіз.'],
 voiceDone:['语音包已导入电视','Voice pack installed on the TV','Озвучка установлена на ТВ','Озвучення встановлено на ТВ','Дауыс жинағы теледидарға орнатылды'],
 voiceUnknown:['电视未确认结果，请先在电视上检查语音包状态。','No confirmation. Check the voice pack status on the TV.','Нет подтверждения. Проверьте озвучку на ТВ.','Немає підтвердження. Перевірте озвучення на ТВ.','Растау келмеді. Дауыс жинағын теледидардан тексеріңіз.'],
 parentQuiz:['家长出题','Parent questions','Вопросы родителей','Запитання батьків','Ата-ана сұрақтары'],
 parentQuizHint:['编写题目，选择孩子使用的题库','Write questions and choose a bank','Создайте вопросы и выберите набор','Створіть запитання та оберіть набір','Сұрақ қосып, жинақ таңдаңыз'],
 icon_shape: ['应用图标形状', 'App icon shape', 'Форма значков', 'Форма значків', 'Белгіше пішіні'],
 icon_rectangle: ['长方形', 'Rectangle', 'Прямоугольник', 'Прямокутник', 'Тіктөртбұрыш'],
 icon_square: ['圆角正方形', 'Rounded square', 'Скруглённый квадрат', 'Заокруглений квадрат', 'Жұмыр бұрышты шаршы'],
 icon_circle: ['圆形', 'Circle', 'Круг', 'Коло', 'Шеңбер'],
 dockSize: ['图标大小','Icon size','Размер значков','Розмір значків','Белгіше өлшемі'],
 dockSmall: ['小','Small','Малый','Малий','Кіші'],
 dockDefault: ['默认','Default','По умолчанию','Типовий','Әдепкі'],
 dockLarge: ['大','Large','Большой','Великий','Үлкен'],
 nameStyle: ['应用名称','App names','Названия приложений','Назви застосунків','Қолданба атаулары'],
 focusedName: ['只显示选中','Focused only','Только выбранное','Лише вибране','Тек таңдалған'],
 allNames: ['全部显示','Show all','Показать все','Показати всі','Барлығын көрсету'],
 largeTitle: ['神奇气泡','Magic effect','Волшебный эффект','Чарівний ефект','Сиқырлы әсер'],
 magicFocus: ['神奇效果','Magic glow','Волшебное сияние','Чарівне сяйво','Сиқырлы жарқыл'], petWallpaper: ['萌宠随动','Playful pets','Игривые питомцы','Грайливі улюбленці','Ойыншыл достар'],
 flipBackground: ['时钟背景','Clock background','Фон часов','Фон годинника','Сағат фоны'],
 flipClassic: ['经典翻页时钟','Classic flip clock','Классические часы','Класичний годинник','Классикалық сағат'],
 flipMagic: ['神奇翻页时钟','Magic flip clock','Часы с размытием','Годинник із розмиттям','Бұлыңғыр фон'],

 profileGreeting: ['自定义问候语', 'Custom greeting', 'Своё приветствие', 'Власне привітання', 'Жеке сәлемдесу'],
 profileGreetingHint: ['输入你想显示的文字', 'Enter your greeting', 'Введите приветствие', 'Введіть привітання', 'Сәлемдесу мәтінін енгізіңіз'],
 profileTitle: ['头像与问候语', 'Avatar and greeting', 'Фото и приветствие', 'Фото й привітання', 'Профиль фотосы мен сәлемдесу'],
 avatarShown: ['显示头像', 'Show profile photo', 'Показывать фото', 'Показувати фото', 'Профиль фотосын көрсету'],
 profileAvatar: ['用户头像', 'Profile photo', 'Фото профиля', 'Фото профілю', 'Профиль фотосы'],
 profileUpload: ['上传头像', 'Upload profile photo', 'Загрузить фото профиля', 'Завантажити фото профілю', 'Профиль фотосын жүктеу'],
 profileAvatarHelp: ['照片将显示在电视桌面的问候语旁。', 'Your photo appears next to the greeting on the TV desktop.', 'Фото будет рядом с приветствием на рабочем столе ТВ.', 'Фото з’явиться біля привітання на екрані ТБ.', 'Фото ТД жұмыс үстеліндегі сәлемдесудің жанында көрсетіледі.'],
 profileRemove: ['移除头像', 'Remove photo', 'Удалить фото', 'Видалити фото', 'Фотоны жою'],
 profileRemoveConfirm: ['移除桌面头像？', 'Remove the desktop photo?', 'Удалить фото с рабочего стола?', 'Видалити фото з робочого столу?', 'Жұмыс үстеліндегі фотоны жою керек пе?'],
 profileSize: ['支持 8 MB 以内的照片', 'Choose a photo up to 8 MB', 'Выберите фото размером до 8 МБ', 'Виберіть фото розміром до 8 МБ', '8 МБ-тан аспайтын фотоны таңдаңыз'],
 greetingShown: ['显示问候语', 'Show greeting', 'Приветствие', 'Привітання', 'Сәлемдесу'],
 timeShown: ['显示时间', 'Show time', 'Время', 'Час', 'Уақыт'],
 dateShown: ['显示日期', 'Show date', 'Дата', 'Дата', 'Күн'],
 weatherShown: ['天气', 'Weather', 'Погода', 'Погода', 'Ауа райы'],
 weatherDetailed: ['详细显示', 'Detailed', 'Подробно', 'Докладно', 'Толық'],
 weatherCompact: ['简洁显示', 'Compact', 'Кратко', 'Стисло', 'Ықшам'],
 updateApk: ['推送安装包更新','Send an update APK','Отправить APK','Надіслати APK','APK жіберу'],
 updateApkHelp: ['仅允许推送与电视当前版本类型一致的 Halo TV 新版安装包，其他应用的安装包会被拒绝。上传后请在电视上确认安装。','Only newer Halo TV APKs matching your TV edition are accepted. Other apps are rejected. Confirm installation on your TV after transfer.','Принимается только новый APK Halo TV той же редакции. Другие приложения отклоняются. Подтвердите установку на телевизоре.','Доступні лише нові APK Halo TV тієї самої редакції. Інші додатки відхиляються. Підтвердьте встановлення на телевізорі.','Тек Halo TV бағдарламасының дәл сол түрінің жаңа APK файлы қабылданады. Басқа қолданбалар қабылданбайды. Теледидарда растаңыз.'],
 updateApkSend: ['发送到电视','Send to TV','Отправить на телевизор','Надіслати на телевізор','Теледидарға жіберу'],
 updateApkSending: ['正在传输并校验安装包…','Sending and checking the APK…','Передача и проверка APK…','Передавання й перевірка APK…','APK жіберіліп, тексерілуде…'],
 updateApkReady: ['安装包已通过校验。请在电视的「控制中心 → 软件更新」确认安装。','APK verified. Confirm under Control Center → Software update on your TV.','APK проверен. Подтвердите на телевизоре: Пункт управления → Обновление ПО.','APK перевірено. Підтвердьте на телевізорі: Центр керування → Оновлення ПЗ.','APK тексерілді. Теледидарда Басқару орталығы → Бағдарламаны жаңарту бөлімінде растаңыз.'],
 updateApkBusy: ['电视正在接收或已有安装包待确认，请先处理当前更新。','The TV is receiving an APK or waiting for confirmation. Finish the current update first.','Телевизор уже принимает APK или ждёт подтверждения.','Телевізор уже приймає APK або очікує підтвердження.','Теледидар APK қабылдап жатыр немесе растауды күтуде.'],
 updateApkFile: ['请选择以 .apk 结尾的安装包。iPhone 请先将安装包保存到「文件」，再从这里选择。','Choose a file ending in .apk. On iPhone, save it to Files first.','Выберите файл .apk. На iPhone сначала сохраните его в «Файлы».','Виберіть файл .apk. На iPhone спочатку збережіть його у «Файли».','.apk файлын таңдаңыз. iPhone құрылғысында алдымен «Файлдар» ішіне сақтаңыз.'],
 updateApkSize: ['请选择不超过 64 MB 的安装包。','Select an APK up to 64 MB.','Выберите APK размером до 64 МБ.','Виберіть APK розміром до 64 МБ.','64 МБ-тан аспайтын APK файлын таңдаңыз.'],
 updateApkSpace: ['电视可用存储空间不足。','The TV is low on storage.','На телевизоре недостаточно места.','На телевізорі недостатньо місця.','Теледидарда бос орын жеткіліксіз.'],
 updateApkWrong: ['这个文件不是可识别的 Halo TV 安装包。','This file is not a readable Halo TV APK.','Это не действительный APK Halo TV.','Це не дійсний APK Halo TV.','Бұл жарамды Halo TV APK файлы емес.'],
 updateApkSignature: ['安装包签名与 Halo TV 发布签名不一致。','The APK does not match the Halo TV release signature.','Подпись APK не совпадает с подписью релиза Halo TV.','Підпис APK не збігається з підписом випуску Halo TV.','APK қолтаңбасы Halo TV шығарылымының қолтаңбасына сәйкес емес.'],
 updateApkSignatureRead: ["电视系统未能读取安装包或当前应用的签名，已安全拒绝。请重新下载完整 APK；若仍失败，请反馈电视型号和 Android 版本。", "The TV could not read signing data. The upload was safely rejected. Download the complete APK again; if it persists, report the TV model and Android version.", "Телевизор не смог прочитать подпись. APK отклонён. Загрузите файл заново; сообщите модель и версию Android.", "Телевізор не зміг прочитати підпис. APK відхилено. Завантажте файл знову; повідомте модель і версію Android.", "Теледидар қолтаңбаны оқи алмады. APK қабылданбады. Қайта жүктеңіз; теледидар үлгісі мен Android нұсқасын хабарлаңыз."],
 updateApkInstalledSignature: ["安装包与电视已安装版本的签名不同，Android 无法覆盖更新。请先反馈电视当前版本和来源，不要直接卸载，以免丢失设置。", "The APK and installed app use different signers. Android cannot update it in place. Report the installed version and source before uninstalling, to avoid losing settings.", "Подпись APK отличается от установленной. Обновление поверх невозможно. Сообщите версию и источник; не удаляйте приложение.", "Підпис APK відрізняється від установленого. Оновлення поверх неможливе. Повідомте версію та джерело; не видаляйте додаток.", "APK пен орнатылған қолданба қолтаңбалары өзгеше. Үстінен жаңарту мүмкін емес. Нұсқа мен дереккөзді хабарлаңыз; қолданбаны жоймаңыз."],
 updateApkCurrent: ["电视当前版本", "Installed on TV", "Установлено на ТВ", "Установлено на ТВ", "Теледидардағы нұсқа"],
 updateApkVariant: ['请选择和电视当前安装类型相同的 Guard、Standard 或 Lite 安装包。','Choose the same edition installed on your TV: Guard, Standard or Lite.','Выберите ту же редакцию: Guard или Standard.','Виберіть те саме видання: Guard або Standard.','Орнатылған нұсқаны таңдаңыз: Guard немесе Standard.'],
 updateApkOlder: ['这个安装包的版本不比电视上已安装的版本新。','This APK is not newer than the installed version.','Версия APK не новее установленной.','Версія APK не новіша за встановлену.','APK нұсқасы орнатылған нұсқадан жаңа емес.'],
 updateApkUnsupported: ['这个安装包需要更高版本的 Android。','This APK requires a newer Android version.','Требуется более новая версия Android.','Потрібна новіша версія Android.','Android жүйесінің жаңа нұсқасы қажет.'],
 updateApkRestricted: ['请先在电视上退出儿童或长辈模式。','Exit Kids or Elders mode on the TV first.','Сначала выйдите из детского или упрощённого режима на телевизоре.','Спочатку вийдіть із дитячого або спрощеного режиму на телевізорі.','Алдымен теледидарда балалар немесе қарттар режимінен шығыңыз.'],
 updateApkFailed: ['传输失败，请检查连接后重试。','Transfer failed. Check the connection and try again.','Передача не удалась. Проверьте подключение.','Передавання не вдалося. Перевірте підключення.','Тасымал сәтсіз аяқталды. Байланысты тексеріңіз.']
};
Object.assign(updateLabels, {
 supportAuthor: ['打赏作者', 'Support the author', 'Поддержать автора', 'Підтримати автора', 'Авторды қолдау'],
 wechatPay: ['微信赞赏码', 'WeChat appreciation code', 'Код поддержки в WeChat', 'Код підтримки у WeChat', 'WeChat қолдау коды'],
 qrOriginal: ['查看赞赏码原图', 'View original image', 'Открыть оригинал', 'Відкрити оригінал', 'Түпнұсқаны ашу'],
 qrSave: ['保存赞赏码', 'Save appreciation code', 'Сохранить код', 'Зберегти код', 'Кодты сақтау'],
 qrInWeChat: ['长按赞赏码，选择微信提供的识别选项。打开赞赏页后，请核对收款人和金额再确认。', 'Press and hold the code and choose the recognition option if WeChat offers it. Check the recipient and amount before confirming.', 'Нажмите и удерживайте код. Если WeChat предложит распознавание, выберите его. Перед подтверждением проверьте получателя и сумму.', 'Натисніть і утримуйте код. Якщо WeChat запропонує розпізнавання, виберіть його. Перед підтвердженням перевірте одержувача та суму.', 'Кодты басып тұрыңыз. WeChat тану мүмкіндігін ұсынса, оны таңдаңыз. Растамас бұрын алушы мен соманы тексеріңіз.'],
 qrInBrowser: ['用微信打开此页，可以长按赞赏码尝试识别。也可以保存原图，在微信「扫一扫」中从相册选取。', 'Open this page in WeChat to try recognizing the code with a long press. You can also save the original and select it from your album in WeChat Scan.', 'Откройте страницу в WeChat и попробуйте распознать код долгим нажатием. Также можно сохранить оригинал и выбрать его из галереи в сканере WeChat.', 'Відкрийте сторінку у WeChat і спробуйте розпізнати код тривалим натисканням. Також можна зберегти оригінал і вибрати його з галереї у сканері WeChat.', 'Бетті WeChat арқылы ашып, кодты басып тұрып тануға болады. Түпнұсқаны сақтап, WeChat сканерінде альбомнан да таңдауға болады.'],
 diagnosticsPage: ['反馈诊断', 'Diagnostics & feedback', 'Диагностика и отзывы', 'Діагностика та відгуки', 'Диагностика және пікірлер'],
 diagnosticsHelp: ['显示诊断后，可复制报告。点「去 GitHub 反馈」会同时复制报告并打开 HaloTV 问题表单。请把报告粘贴到「截图、录屏或日志」，补充复现步骤，并检查是否含个人信息。', 'Show diagnostics to read the report. “Report on GitHub” copies it and opens the HaloTV issue form. Paste under “Screenshots or logs”, add steps to reproduce, and check for personal information.', 'Откройте диагностику, чтобы прочитать отчёт. Кнопка GitHub скопирует его и откроет форму HaloTV. Вставьте отчёт в поле для журналов, добавьте шаги и проверьте личные данные.', 'Відкрийте діагностику, щоб прочитати звіт. Кнопка GitHub скопіює його й відкриє форму HaloTV. Вставте звіт у поле для журналів, додайте кроки та перевірте особисті дані.', 'Есепті оқу үшін диагностиканы ашыңыз. GitHub түймесі есепті көшіріп, HaloTV пішінін ашады. Есепті журналдар өрісіне қойыңыз, қайталау қадамдарын қосып, жеке деректерді тексеріңіз.'],
 diagnosticsPaste: ['诊断信息已复制，请粘贴到 GitHub 表单的「截图、录屏或日志」一栏。', 'Diagnostics copied. Paste them under “Screenshots or logs” on GitHub.', 'Диагностика скопирована. Вставьте её в поле для журналов на GitHub.', 'Діагностику скопійовано. Вставте її в поле для журналів на GitHub.', 'Диагностика көшірілді. Оны GitHub-тағы журналдар өрісіне қойыңыз.'],
});
Object.assign(updateLabels, {
 wallpapers: ['壁纸与屏保','Wallpaper & screensaver','Обои и заставка','Шпалери й заставка','Тұсқағаз және экран сақтағыш'],
 perRow: ['每排 {n} 个','{n} per row','В ряду {n}','У ряду {n}','Қатарда {n}'],
 appTotal: ['{n} 个应用','Apps · {n}','Приложений · {n}','Застосунків · {n}','Қолданбалар · {n}'],
 inputPage:['信号源','Inputs','Источники сигнала','Джерела сигналу','Сигнал көздері'],
 inputHint:['选择要在桌面显示的信号源','Choose inputs to show on Home','Выберите входы для главного экрана','Виберіть входи для головного екрана','Басты экранға кірістерді таңдаңыз'],
 noInput:['电视暂未提供可添加的信号源。请检查电视的输入设置。','No inputs available. Check the TV’s input settings.','Нет доступных входов. Проверьте настройки телевизора.','Немає доступних входів. Перевірте налаштування телевізора.','Қолжетімді кіріс жоқ. Теледидар баптауларын тексеріңіз.'],
 startup:['开机自动进入此模式','Enter this mode on startup','Открывать этот режим при запуске','Вмикати цей режим під час запуску','Іске қосылғанда осы режимге кіру'],
 startupHint:['保存后，下次开机或唤醒时生效。儿童模式和长辈模式只能选一个自动进入。','Applies at the next startup or wake. Only one mode can start automatically.','Действует при следующем включении или пробуждении. Автозапуск доступен только для одного режима.','Діє після наступного ввімкнення чи пробудження. Автозапуск доступний лише для одного режиму.','Келесі қосылғанда немесе оянғанда күшіне енеді. Бір режим ғана автоматты түрде қосылады.'],
 pickFirst:['请先勾选至少一个应用，再开启自动进入。','Select at least one app before enabling automatic entry.','Сначала выберите хотя бы одно приложение.','Спочатку виберіть хоча б одну програму.','Алдымен кемінде бір қолданба таңдаңыз.'],
 dockTitle: ['电视底栏','TV Dock','Панель ТВ','Панель ТБ','Теледидар тақтасы'],
 otherApps: ['其他应用','Other apps','Другие приложения','Інші застосунки','Басқа қолданбалар'],
 appGuide: ['长按拖动排序，轻点修改图标和名称','Hold to reorder. Tap to change the icon or name.','Удерживайте и перетащите. Касание меняет значок и имя.','Утримуйте й перетягніть. Торкніться, щоб змінити назву або значок.','Реттеу үшін басып тұрып сүйреңіз. Атауы мен белгішесін өзгерту үшін түртіңіз.'],
 sortGuide: ['用箭头调整顺序，前 {n} 个应用显示在底栏','Use the arrows to reorder. The first {n} appear in the Dock.','Перемещайте стрелками. Первые {n} будут на панели.','Переміщуйте стрілками. Перші {n} будуть на панелі.','Ретті көрсеткілермен өзгертіңіз. Алғашқы {n} қолданба тақтада көрінеді.'],
 editList: ['编辑','Edit','Изменить','Змінити','Өңдеу'],
 finishEdit: ['完成','Done','Готово','Готово','Дайын'],
 appEditor: ['编辑应用','Edit app','Изменить приложение','Змінити застосунок','Қолданбаны өңдеу'],
 appTitle: ['应用名称','App name','Название','Назва','Атауы'],
 appIconLabel: ['应用图标','App icon','Значок','Значок','Белгіше'],
 newIcon: ['上传新图标','Upload new icon','Загрузить значок','Завантажити значок','Белгішені жүктеу'],
 archiveApp: ['隐藏应用','Hide app','Скрыть приложение','Приховати застосунок','Қолданбаны жасыру'],
 hiddenTitle: ['已隐藏的应用','Hidden apps','Скрытые приложения','Приховані застосунки','Жасырын қолданбалар'],
 clearName: ['清除名称','Clear name','Очистить название','Очистити назву','Атауды тазалау'],
 saveChanges: ['正在同步…','Saving…','Сохранение…','Збереження…','Сақталуда…'],
 partialSave: ['部分更改已保存，请核对后重试','Some changes were saved. Check and retry.','Часть изменений сохранена. Проверьте и повторите.','Частину змін збережено. Перевірте й повторіть.','Кейбір өзгерістер сақталды. Тексеріп, қайталаңыз.'],
 noMoreApps: ['其他应用会显示在这里','Other apps will appear here','Здесь появятся другие приложения','Тут з’являться інші застосунки','Мұнда басқа қолданбалар көрсетіледі'],
});
Object.assign(updateLabels,{
 apps:['应用与图标','Apps & icons','Приложения и значки','Застосунки й значки','Қолданбалар мен белгішелер'],
 family:['儿童与长辈','Kids & elders','Дети и старшие','Діти та старші','Балалар мен үлкендер'],
 personalize:['桌面与时钟','Desktop & clock','Экран и часы','Екран і годинник','Экран және сағат'],
 addPhotos:['上传照片','Upload photos','Загрузить фото','Додати фото','Фото жүктеу'],
 addVideo:['上传视频','Upload video','Загрузить видео','Додати відео','Бейне жүктеу'],
 deviceConnected:['已连接','Connected','Подключено','Підключено','Қосылған'],
 deviceOffline:['未连接','Offline','Нет связи','Немає зв’язку','Байланыс жоқ'],
 loading:['正在加载…','Loading…','Загрузка…','Завантаження…','Жүктелуде…'],
 back:['返回','Back','Назад','Назад','Артқа'],
 saved:['已同步到电视','Synced to TV','Синхронизировано с ТВ','Синхронізовано з ТБ','Теледидармен синхрондалды'],
 up:['上移','Move up','Выше','Вище','Жоғары'],
 down:['下移','Move down','Ниже','Нижче','Төмен'],
 myDesktop:['我的桌面','My desktop','Мой экран','Мій екран','Менің экраным'],
 aboutSettings:['关于与语言','About & language','О приложении и язык','Про застосунок і мова','Қолданба және тіл'],
 homeWallpapers:['壁纸与屏保','Wallpapers','Обои','Шпалери','Тұсқағаз'],
 homeDonate:['打赏作者','Support','Донат','Подяка','Қолдау'],
 homeFeedback:['问题反馈','Feedback','Отзывы','Відгуки','Пікір'],
 browseMedia:['浏览壁纸','Browse wallpapers','Обзор обоев','Перегляд шпалер','Тұсқағаздарды қарау'],
 tvMedia:['电视上的素材','On this TV','На телевизоре','На телевізорі','Теледидарда'],
 imageLibrary:['必应壁纸','Bing wallpapers','Обои Bing','Шпалери Bing','Bing тұсқағаздары'],
 movieLibrary:['在线视频壁纸','Online video wallpapers','Видеообои онлайн','Відеошпалери онлайн','Онлайн бейне тұсқағаздар'],
 saverSettings:['屏保设置','Screensaver settings','Настройки заставки','Налаштування заставки','Экран сақтағыш баптаулары'],
 photosOnTV:['本地照片','Local photos','Местные фото','Локальні фото','Жергілікті фотолар'],
 videosOnTV:['本地视频','Local videos','Местное видео','Локальне відео','Жергілікті бейнелер'],
 sendApk:['推送安装包','Send APK','Передать APK','Надіслати APK','APK жіберу'],
 refreshPreview:['刷新桌面预览','Refresh desktop preview','Обновить снимок экрана','Оновити знімок екрана','Экран көрінісін жаңарту'],
 shortcutsGroup:['桌面快捷操作','Home shortcuts','Быстрые действия','Швидкі дії','Жылдам әрекеттер'],
 infoGroup:['桌面信息','Desktop information','Информация на экране','Дані на екрані','Экрандағы ақпарат'],
 appearanceGroup:['桌面外观','Desktop appearance','Оформление','Оформлення','Көрініс'],
 islandInfo:['开启后，可在桌面查看支持的音乐应用正在播放的歌曲。','Show what’s playing in supported music apps on the TV desktop.','Показывать треки из поддерживаемых приложений на главном экране.','Показувати треки з підтримуваних застосунків на головному екрані.','Қолдау көрсетілетін қолданбалардағы әндер негізгі экранда көрсетіледі.'],
});
Object.assign(updateLabels,{
 family_hint:["选择 3–10 张照片，拼成一张家庭壁纸。", "Combine 3–10 photos into one wallpaper.", "Создайте обои из 3–10 фото.", "Створіть шпалери з 3–10 фото.", "3–10 суреттен тұсқағаз жасаңыз."],
 family_send:["上传家庭照片", "Upload family photos", "Загрузить семейные фото", "Завантажити сімейні фото", "Отбасылық суреттерді жүктеу"],
 family_local:["仅保存在电视上，最多 10 张。请在电视的家庭相册中选择并应用。", "Stored only on TV, up to 10. Choose and apply in Family album on TV.", "До 10 фото только на ТВ. Выберите их в семейном альбоме ТВ.", "До 10 фото лише на ТВ. Виберіть їх у сімейному альбомі ТВ.", "Тек теледидарда, 10 суретке дейін. Альбомнан таңдап қолданыңыз."],
 builtins:['神奇壁纸','Magic wallpapers','Волшебные обои','Чарівні шпалери','Сиқырлы тұсқағаздар'],
 builtinWeather:['所有神奇壁纸联动天气','Weather for all magic wallpapers','Погода на всех волшебных обоях','Погода на всіх чарівних шпалерах','Барлық сиқырлы тұсқағазда ауа райы'],
 magicFollowShape:['神奇效果 跟随应用图标形状','Match app icon shape in Magic App','Форма значков в Magic App как на рабочем столе','Форма значків у Magic App як на робочому столі','Magic App белгішелері жұмыс үстелімен бірдей'],
 magicShapeNote:['关闭后，壁纸图标固定为圆角正方形。','Off uses rounded squares on the wallpaper.','Если выключить, на обоях будут скруглённые квадраты.','Якщо вимкнути, на шпалерах будуть заокруглені квадрати.','Өшіргенде бұрышы дөңгеленген шаршылар көрсетіледі.'],
 unavailableHd:['无法播放，请检查分辨率或格式','Check resolution or format','Проверьте разрешение или формат','Перевірте роздільність або формат','Ажыратымдылықты не пішімді тексеріңіз'],
 onlineMix:['在线视频轮播','Shuffle online videos','Видео из сети','Відео з мережі','Желідегі бейнелер'],
 localMix:['本地视频轮播','Shuffle local videos','Локальные видео','Локальні відео','Жергілікті бейнелер'],
 videoWallpaper:['动态壁纸','Video wallpaper','Видеообои','Відеошпалери','Бейне тұсқағаз'],
});
const updateLanguages = ['zh','en','ru','uk','kk'];
for (const [key, translations] of Object.entries(updateLabels)) {
 const entry = 'halo_' + key;
 KEYS.push(entry);
 for (const language of LANGS) {
  const text = translations[updateLanguages.indexOf(language)] || translations[1];
  TEXTS[language].push(text);
  I18N[language][entry] = text;
 }
}
const iconFiles={home:'squares-four',inputPage:'monitor-play',desktop:'palette',clock:'clock',avatar:'user',looks:'images',kids:'baby',elders:'eyeglasses',parentQuiz:'exam',remote:'game-controller',island:'music-notes',more:'gear-six',about:'info',donate:'coffee',upload:'cloud-arrow-up',updateApk:'monitor-arrow-up',refresh:'arrows-clockwise',back:'caret-left',next:'caret-right',personalize:'sliders-horizontal',static:'image',live:'play-circle',saver:'monitor-play',diagnostics:'first-aid-kit',comment:'chat-circle-dots',family:'users-three',drag:'list',others:'stack',hiddenApps:'eye-slash',clear:'x-circle',check:'check',synced:'check-circle',uploadImage:'image-square',add:'plus-circle',up:'arrow-up',down:'arrow-down'};
function icon(name){
 const ns='http://www.w3.org/2000/svg', i=document.createElementNS(ns,'svg'), use=document.createElementNS(ns,'use');
 i.setAttribute('class','halo-icon'); i.setAttribute('aria-hidden','true');
 i.setAttribute('viewBox','0 0 256 256'); i.setAttribute('fill','currentColor');
 use.setAttribute('href','#ph-'+(iconFiles[name]||iconFiles.more)); i.appendChild(use); return i;
}
const lite = window.haloLite === true;
const integrated = haloInitialTab.startsWith('assistant-') || history.state?.integrated === true;
const initial = haloInitialTab.startsWith('assistant-') ? haloInitialTab.slice(10) : haloInitialTab;
const pageIds=['dashboard','home','inputPage','desktop','clock','avatar','looks','static','builtins','live','saver','gallery','family','parentQuiz','remote',...(!lite?['island']:[]),'about','donate','updateApk','diagnostics'];
const page=id=>document.querySelector(`section[data-tab="${id}"]`);
for(const id of pageIds){if(!TABS.includes(id))TABS.push(id);if(!page(id)){const s=el('section');s.dataset.tab=id;s.hidden=true;$('main').append(s);}TITLES[id]='halo_'+({home:'appsTitle',avatar:'profileTitle',looks:'uploadTitle',gallery:'browse',about:'aboutSettings'}[id]||id);}
$('nav').hidden=true;
const main = $('main');
const header=$('header');const title=$('#title');header.className='halo-header';header.replaceChildren();
const back=el('button','halo-back');back.type='button';back.setAttribute('aria-label',H('back'));back.append(icon('back'),el('span','',H('back')));back.onclick=()=>goBack();
header.append(back, title);
const legacyBack=el('button');legacyBack.id='homeBack';legacyBack.hidden=true;legacyBack.onclick=()=>{arrView=null;renderArrange('back');};header.append(legacyBack);
const oldLooks=page('looks');const legacy=el('div');legacy.hidden=true;legacy.id='halo-legacy';$('main').append(legacy);
while(oldLooks.firstChild)legacy.append(oldLooks.firstChild);
const moreLegacy=page('more');while(moreLegacy.firstChild)legacy.append(moreLegacy.firstChild);
function card(label){const c=el('div','halo-card');if(label)c.append(el('h2','',H(label)));return c;}
function routeRow(id,label,hint,iconName){const b=el('button','halo-route');b.type='button';b.dataset.route=id;b.append(icon(iconName||id));const text=el('span','halo-route-text');text.append(el('b','',H(label)));if(hint)text.append(el('small','',H(hint)));b.append(text,icon('next'));b.lastChild.classList.add('halo-chevron');b.onclick=()=>show(id);return b;}
function group(...rows){const g=el('div','halo-group');g.append(...rows);return g;}
const dashboard = page('dashboard');
if (lite) {
 const wording = {
  remote: ['焦点与按键','Focus & buttons','Фокус и пульт','Фокус і пульт','Фокус және пульт'],
  live: ['本地视频屏保', 'Local video screensaver', 'Локальное видео', 'Локальне відео', 'Жергілікті бейне'],
  wallpapersHint: ['必应图片、本地照片与屏保', 'Bing, local photos and screensavers', 'Bing, фото и заставка', 'Bing, фото й заставка', 'Bing, фото және экран сақтағыш'],
 };
 for (const [key, values] of Object.entries(wording)) LANGS.forEach((lang, i) => { I18N[lang]['halo_' + key] = values[updateLanguages.indexOf(lang)] || values[1]; });
}
const homeHeader = el('header','halo-home-brand');
const logo = el('img');
logo.alt = ''; logo.src = base + 'logo.png'; logo.width = logo.height = 44;
const status = el('span','halo-connected pending',H('loading'));
status.setAttribute('role','status');
function glyphButton(name, label, action) {
 const b=el('button','halo-glyph');
 b.type='button'; b.append(icon(name)); b.setAttribute('aria-label',label); b.onclick=action;
 return b;
}
homeHeader.append(logo, el('h1','','HaloTV'), status,
 glyphButton('about',H('aboutSettings'),()=>show('about')));

const previewButton = el('button','halo-tv-preview');
previewButton.type = 'button';
previewButton.setAttribute('aria-label',H('refreshPreview'));
previewButton.setAttribute('aria-describedby','halo-preview-hint');
const preview=el('img');
preview.alt=H('myDesktop'); preview.hidden=true; preview.decoding='async';
const previewState=el('span','halo-preview-state',H('loading'));
previewState.setAttribute('role','status');
previewButton.append(preview,previewState);
previewButton.onclick=()=>refreshPreview(true);
const previewNote=el('p','sr-only',H('previewHint'));
previewNote.id='halo-preview-hint';

function homeAction(destination,label,symbol=destination) {
 const b=el('button','halo-home-action');
 b.type='button'; b.dataset.page=destination;
 const detail={looks:'uploadTitle',updateApk:'updateApk',donate:'supportAuthor',diagnostics:'diagnosticsPage'}[destination];
 if (detail) b.setAttribute('aria-label',H(detail));
 b.append(icon(symbol),el('span','',H(label)));
 b.onclick=()=>show(destination);
 return b;
}
// The native home already owns these four actions. A deep link still opens its
// destination directly, without mounting a second copy in the embedded view.
const tvBlock=el('div','tv-block');
tvBlock.append(previewNote,previewButton);
if(!integrated){
 const quickActions=el('div','quick-actions');
 quickActions.append(homeAction('looks','uploadTitle','upload'),homeAction('updateApk','sendApk'),
   homeAction('donate','homeDonate'),homeAction('diagnostics','homeFeedback','comment'));
 tvBlock.append(el('h2','pocket-caption',H('quickTitle')),quickActions);
}
const values=[];
function valueRow(id,label,key){
 const row=routeRow(id,label), value=el('small','pocket-value');
 row.insertBefore(value,row.lastChild);
 values.push([value,id,key]);
 return row;
}
const homeLinks=group(valueRow('clock','clock','clockPosition'),valueRow('desktop','dockLook','iconShape'),
 routeRow('avatar','profileTitle'),...(!lite?[routeRow('island','island')]:[]),
 valueRow('remote','remote','uiSounds'));
homeLinks.classList.add('home-links');
if(integrated)homeLinks.append(routeRow('about','aboutSettings'));
const preferences=el('div','pocket-preferences');
preferences.append(el('h2','pocket-caption',H('deskTitle')),homeLinks);
dashboard.append(tvBlock,preferences);
function updateConnection(online) {
 status.textContent=H(online?'deviceConnected':'deviceOffline');
 status.classList.remove('pending');
 status.classList.toggle('offline', !online);
 const sync=$('#arrangeSync');
 if(sync) sync.hidden=!online || arrSaving;
}
const editApps=el('button','app-edit-action',H('editList'));
editApps.type='button'; editApps.hidden=true;
editApps.onclick=()=>{
 if(!state || arrSaving || arrDragging)return;
 editingOrder=!editingOrder;
 renderArrange(false);
};
header.append(editApps);
phoneUi={icon,H,editApps,glyphButton,updatePocket,pinInput:(id,on)=>save("api/source/pin",{id,pinned:on?"1":"0"})};
page('inputPage').append($('#inputsBox'));
let inputRequest = 0;
async function discoverInputs() {
 const request = ++inputRequest;
 $('#inputsBox').hidden = false;
 $('#inputsBox .foot').hidden = true;
 delete $('#inputs').dataset.stamp;
 $('#inputs').replaceChildren(el('p','empty',H('loading')));
 try {
  const next = await readWithDeadline(signal => api('api/inputs',null,signal));
  if (tab !== 'inputPage' || request !== inputRequest) return;
  if (!state) take(next);
  else { state.inputs = next.inputs; renderInputs(); }
 } catch (_) {
  if (tab === 'inputPage' && request === inputRequest) {
   $('#inputs').replaceChildren(el('p','empty',H('failed')));
  }
 }
}
const langRow=$('#lang').closest('.list');
if (langRow) {
 langRow.firstElementChild.hidden=true;
 page('about').append(langRow);
}
page('about').append(el('p','halo-note',H('privacy')));
// Keep weather geocoding, diagnosis, arrangement, and upload handlers from the existing engine.
const weatherSwitch=$('#swWeather');weatherSwitch.closest('label').hidden=true;
const weatherBox=weatherSwitch.closest('.list');const weatherTitle=weatherBox.previousElementSibling;weatherTitle.textContent=H('weatherCity');weatherTitle.className='halo-section-label';page('clock').append(weatherTitle,weatherBox,$('#wxHint'),$('#cityStatus'));window.haloAuthorizeWeather=()=>authorize();
const showDiagnostics = el('button', 'item tint center', t('diag_show'));
showDiagnostics.type = 'button';
const diagnosticsButtonRow = el('div', 'list');
diagnosticsButtonRow.append(showDiagnostics);
const diagnosticReport = el('pre', 'diag');
diagnosticReport.hidden = true;
const diagnosticCopy = el('button', 'btn', t('diag_copy'));
diagnosticCopy.type = 'button';
const diagnosticGithub = el('a', 'btn plain', t('diag_github'));
const issueForm = 'https://github.com/Null9797/halo-tv/issues/new?template=bug_report.yml';
diagnosticGithub.href = issueForm;
diagnosticGithub.target = '_blank';
diagnosticGithub.rel = 'noopener noreferrer';
const diagnosticActions = el('div', 'row halo-diagnostic-actions');
diagnosticActions.hidden = true;
diagnosticActions.append(diagnosticCopy, diagnosticGithub);
const diagnosticInfo=el('div','halo-card diagnostic-info');
diagnosticInfo.append(icon('diagnostics'),el('p','',H('diagnosticsHelp')));
page('diagnostics').append(diagnosticInfo,diagnosticsButtonRow,diagnosticReport,diagnosticActions);

// Match Aerial's on-demand report and copy flow with HaloTV's public form fields.
function diagnosticIssueUrl(text) {
  const url = new URL(issueForm);
  const modelLine = text.match(/^Device +(.+?) \(device /m)?.[1];
  const model = modelLine?.split(' / ').pop();
  const build = text.match(/^Halo TV +(\S+) \(\d+\) (standard|guard|lite),/m);
  const android = text.match(/^Android +(.*?\(SDK \d+\))/m)?.[1];
  const edition = build?.[2];
  for (const [field, value, limit] of [
    ['model', model, 80], ['version', build?.[1], 40], ['android', android, 48],
    ['edition', edition && edition[0].toUpperCase() + edition.slice(1), 16],
  ]) {
    if (value) url.searchParams.set(field, value.slice(0, limit));
  }
  const summary = ['Screen', 'Home Guard', 'Weather'].flatMap(key => {
    const value = text.match(new RegExp('^' + key + ' +(.+)$', 'm'))?.[1];
    return value ? [key + ': ' + value.slice(0, 160)] : [];
  }).join('\n');
  if (summary) {
    url.searchParams.set('evidence', summary.slice(0, 320));
    if (url.href.length > 2600) url.searchParams.delete('evidence');
  }
  return url.href;
}

showDiagnostics.onclick = async () => {
  showDiagnostics.disabled = true;
  showDiagnostics.textContent = t('diag_collecting');
  const controller = new AbortController();
  const timeout = setTimeout(() => controller.abort(), 25000);
  try {
    const response = await fetch(base + 'api/diagnostics', { cache: 'no-store', signal: controller.signal });
    if (!response.ok) throw Error('diagnostics');
    const text = await response.text();
    if (!text.trim()) throw Error('diagnostics');
    diagnosticReport.textContent = text;
    diagnosticGithub.href = diagnosticIssueUrl(text);
    diagnosticReport.hidden = false;
    diagnosticActions.hidden = false;
    diagnosticsButtonRow.hidden = true;
  } catch (_) {
    toast(t('toast_diag_fail'));
  } finally {
    clearTimeout(timeout);
    showDiagnostics.disabled = false;
    showDiagnostics.textContent = t('diag_show');
  }
};

// Match Aerial's synchronous copy while the click is active, including plain HTTP phone pages.
function copyDiagnosticReport() {
  const text = diagnosticReport.textContent;
  const x = window.scrollX, y = window.scrollY;
  const temporary = document.createElement('textarea');
  temporary.value = text;
  temporary.readOnly = true;
  temporary.setAttribute('aria-hidden', 'true');
  temporary.style.cssText = 'position:fixed;top:0;left:-9999px;width:1px;height:1px;opacity:0;font-size:16px';
  document.body.append(temporary);
  let copied = false;
  try {
    temporary.focus({ preventScroll: true });
    temporary.select();
    temporary.setSelectionRange(0, text.length);
    copied = document.execCommand('copy');
  } catch (_) {
  } finally {
    temporary.remove();
    if (window.scrollX !== x || window.scrollY !== y) window.scrollTo(x, y);
  }
  if (!copied) {
    const selection = window.getSelection();
    if (selection) {
      const range = document.createRange();
      range.selectNodeContents(diagnosticReport);
      selection.removeAllRanges();
      selection.addRange(range);
    }
  }
  return copied;
}

diagnosticCopy.onclick = () => toast(t(copyDiagnosticReport() ? 'toast_copied' : 'toast_copy_manual'));
diagnosticGithub.onclick = () => toast(copyDiagnosticReport() ? H('diagnosticsPaste') : t('toast_copy_manual'));

const about=card();const aboutLogo=logo.cloneNode();aboutLogo.className='about-logo';about.append(aboutLogo);about.append(el('p','',H('attribution')),el('p','',H('free')),el('h2','',H('gallerySource')),el('p','',H('bingNotice')));if(!lite)about.append(el('p','',H('videoNotice')));for(const url of ['https://github.com/Null9797/halo-tv','https://halo-tv.pages.dev/','https://pan.quark.cn/s/96c264d59e08','https://github.com/pengchujin/aerial-tv','https://github.com/ygnstudio/bing_wallpaper_archive',...(!lite?['https://github.com/theothernt/AerialViews']:[])]){const a=el('a','',url);a.href=url;a.target='_blank';a.rel='noopener';const p=el('p');p.append(a);about.append(p);}page('about').append(about);
const settingRoots={};for(const id of ['desktop','clock','saver','live','remote',...(!lite?['island']:[])]){const root=card();root.id='halo-settings-'+id;settingRoots[id]=root;page(id).prepend(root);}
const opt=(v,k)=>[v,H(k)];
const soundOptions=[opt('crystal','crystal'),opt('mix','toneMix'),opt('air','toneAir'),opt('wave','toneWave'),opt('pulse','tonePulse'),opt('chime','toneChime'),opt('drop','toneDrop'),opt('bloom','toneBloom'),opt('bounce','toneBounce'),opt('off','silent'),opt('tv','tv')];
const fields={desktop:[['homeLayout','layout',[opt(0,'single'),opt(1,'peek'),opt(2,'doubleRow')]],['homeColumns','columns',[[4,'4'],[5,'5'],[6,'6'],[7,'7'],[8,'8'],[9,'9'],[10,'10']]],['appNameStyle','nameStyle',[opt(0,'focusedName'),opt(1,'allNames'),opt(2,'largeTitle')]],['plateStyle','plate',[opt(0,'frosted'),opt(1,'liquid'),opt(2,'none')]],['dockSize','dockSize',[opt(0,'dockSmall'),opt(1,'dockDefault'),opt(2,'dockLarge')]],['focusStyle','focus',[opt('standard','standard'),opt('high_contrast','contrast'),opt('liquid_slide','slide'),opt('magic','magicFocus')]],['clockTextColor','color',[opt(3,'auto'),opt(0,'white'),opt(1,'gray'),opt(2,'black')]],['settingsIconVisibility','visibility',[opt(0,'always'),opt(1,'fade'),opt(2,'hidden')]]],clock:[['clockPosition','clockPosition',[opt(0,'statusLeft'),opt(2,'center'),opt(3,'statusbar')]],['clockSizeMode','clockSize',[opt(0,'normal'),opt(1,'large'),opt(2,'desktop_extra_large')]],['clockLight','desktop_weight',[opt(false,'desktop_bold'),opt(true,'desktop_light')]],['clockHours','format',[opt('system','auto'),opt('24','h24'),opt('12','h12')]],['showHomeTime','timeShown'],['showHomeDate','dateShown'],['weatherDisplay','weatherShown',[opt('detailed','weatherDetailed'),opt('simple','weatherCompact'),opt('off','off')]],['showLunarDate','lunar'],['showNetworkSpeed','netRate'],['deviceCapacityPosition','capacity',[opt(1,'weatherDetailed'),opt(2,'weatherCompact'),opt(0,'capacityOff')]]],saver:[['screensaverMinutes','saverStart',[opt(0,'never'),...[2,5,10,20].map(n=>[n,n+' '+H('min')])]],['backStartsScreensaver','backSaver'],['flipClock24Hour','flipFormat',[opt(true,'h24'),opt(false,'h12')]],['flipClockDimText','flipDim'],['flipClockSeconds','seconds'],['flipClockMagic','flipBackground',[opt(false,'flipClassic'),opt(true,'flipMagic')]],['screensaverClock','saverClock'],['screensaverCaption','saverCaption'],['aerialQuality','quality',[opt('auto','auto'),['1080p','1080p'],['4k','4K'],['dolby_vision','4K Dolby Vision']]]],live:[['localVideoOrder','localOrder',[opt(0,'defaultOrder'),opt(2,'filenameOrder'),opt(1,'randomOrder')]],['videoWallpaperMuted','mute'],['videoWallpaperFit','fit'],['wallpaperAlwaysMoves','motion']],remote:[['uiSounds','sound',soundOptions],['effects','effects',[opt('lite','smooth'),opt('auto','balanced'),opt('full','visual')]]]};
if (lite) {
  fields.remote = [['uiSounds','sound',soundOptions]];
  fields.saver = fields.saver.filter(([key]) => key !== 'aerialQuality');
  fields.live = [];
}
fields.remote.unshift(fields.desktop.find(([key])=>key==='focusStyle'));
fields.desktop = fields.desktop.filter(([key])=>key!=='focusStyle');
fields.desktop.splice(fields.desktop.findIndex(([key])=>key==='dockSize'),0,
 ['iconShape','icon_shape',[opt(0,'icon_rectangle'),opt(1,'icon_square'),opt(2,'icon_circle')]]);
if(!lite) fields.clock.splice(1,0,['clockMaterial','clockMaterial',[opt('glass','materialGlass'),opt('frosted','materialFrosted')]]);
if(!lite) fields.island = [['islandEnabled','islandEnabled'],['islandMusic','islandMusic']];
let writeTail = Promise.resolve();
let reconcileSettings = false;
function save(path,body) {
 const payload = new URLSearchParams(body);
 queuedWrites++;
 pollRevision++;
 const task = writeTail.then(() => saveNow(path,payload));
 writeTail = task.catch(() => false);
 return task;
}
async function saveNow(path,body) {
 try {
  if (reconcileSettings) {
   take(await readWithDeadline(signal => api('api/state', null, signal)));
   reconcileSettings = false;
  }
  const write = () => readWithDeadline(signal => api(path, body, signal), 10000);
  let result = await write();
  if (result.kidsLocked && await authorize()) result = await write();
  if (result.saved === false || result.kidsLocked) {
   take(result); toast(H(result.desktopLocked ? 'desktopLocked' : result.onlineVideoOff ? 'onlineVideoOff' : 'failed'), true); return false;
  }
  take(result); toast(H('saved')); return true;
 } catch (e) {
  if (e.definitelyRejected) { toast(H('failed'), true); return false; }
  reconcileSettings = true;
  uncertainNoticeUntil = Date.now() + 6000;
  toast(t('request_outcome_unknown'), true);
  return false;
 } finally { queuedWrites--; pollRevision++; }
}
// Remote & sound, clock and other settings may be changed in rapid succession on a phone.
function saveSetting(key, value) {
 return save('api/halo/settings',{key,value});
}
function settingRow(key,label,options){const row=el('label','halo-row');row.append(el('span','',H(label)));const input=el(options?'select':'input');input.dataset.haloKey=key;if(options){for(const [value,text]of options){const o=el('option','',text);o.value=String(value);input.append(o);}input.value=String(state.halo[key]);}else{input.type='checkbox';input.checked=state.halo[key]===true;}input.onchange=async()=>{input.disabled=true;const value=options?input.value:String(input.checked);const ok=await saveSetting(key,value);if(!ok){if(options)input.value=String(state.halo[key]);else input.checked=!!state.halo[key];}input.disabled=false;};row.append(input);return row;}
function renderProfile(root) {
  const row = el('form', 'halo-row halo-profile-greeting');
  row.append(el('span', '', H('profileGreeting')));
  const input = el('input');
  input.type = 'text';
  input.maxLength = 120;
  input.placeholder = H('profileGreetingHint');
  input.setAttribute('aria-label', H('profileGreeting'));
  input.value = state.halo.customGreeting || '';
  const apply = el('button', 'halo-action', H('confirm'));
  apply.type = 'submit';
  row.append(input, apply);
  row.onsubmit = async event => {
    event.preventDefault();
    apply.disabled = true;
    await save('api/halo/settings', {key: 'customGreeting', value: input.value});
    apply.disabled = false;
  };
  root.append(row);

}

const avatarEditor = card();
page('avatar').append(avatarEditor);
let avatarStamp;
function renderAvatar() {
  if (!state?.halo) return;
  const { hasAvatar, avatarRevision, showHomeAvatar, showHomeGreeting, customGreeting } = state.halo;
  const stamp = JSON.stringify([hasAvatar, avatarRevision, showHomeAvatar, showHomeGreeting, customGreeting]);
  if (stamp === avatarStamp) return;
  avatarStamp = stamp;
  const avatar = el('div', 'profile-badge');
  if (hasAvatar) {
    const photo = el('img');
    photo.alt = H('profileAvatar');
    photo.src = base + 'api/halo/avatar?v=' + encodeURIComponent(avatarRevision || '');
    photo.className='profile-img';
    avatar.append(photo);
  }else avatar.append(icon('avatar'));
  const picker = el('input');
  picker.type = 'file';
  picker.accept = 'image/*';
  picker.hidden = true;
  const upload = el('button', 'halo-action', H('profileUpload'));
  upload.onclick = () => picker.click();
  picker.onchange = async () => {
    const file = picker.files[0];
    if (!file) return;
    picker.value = '';
    if (file.size < 1 || file.size > 8 * 1024 * 1024) { toast(H('profileSize'), true); return; }
    upload.disabled = true;
    try {
      const send = async () => {
        const response = await fetch(base + 'api/halo/avatar', {
          method: 'POST', body: file, headers: pinHeaders({'Content-Type': 'application/octet-stream'}),
        });
        if (!response.ok) throw new Error(response.status);
        const next = await response.json();
        kidsRefused(next);
        return next;
      };
      let next = await send();
      if (next.kidsLocked && await authorize()) next = await send();
      if (!next.saved || next.kidsLocked) {
        toast(H(next.desktopLocked ? 'desktopLocked' : 'failed'), true);
        return;
      }
      take(next);
      toast(H('saved'));
    } catch (_) { toast(H('failed'), true); }
    finally { upload.disabled = false; }
  };
  avatar.append(picker, upload);
  if (hasAvatar) {
    const remove = el('button', 'halo-action secondary', H('profileRemove'));
    remove.onclick = async () => {
      if (!window.confirm(H('profileRemoveConfirm'))) return;
      remove.disabled = true;
      await save('api/halo/avatar/remove', {});
      remove.disabled = false;
    };
    avatar.append(remove);
  }
  avatarEditor.replaceChildren(avatar,el('p','halo-note',H('profileAvatarHelp')));
  renderProfile(avatarEditor);
  avatarEditor.append(settingRow('showHomeAvatar', 'avatarShown'), settingRow('showHomeGreeting', 'greetingShown'));
}
function choiceList(root,key,title,options,limit) {
 const box=el('fieldset','halo-choice-list');
 box.append(el('legend','',H(title)));
 const chosen=state.halo[key]||[];
 for(const [value,name] of options) {
  const row=el('label','halo-row'), input=el('input');
  input.type='checkbox'; input.checked=chosen.includes(value);
  input.disabled=!input.checked && chosen.length>=limit;
  const order=limit===3 && input.checked ? (chosen.indexOf(value)+1)+' · ' : '';
  row.append(el('span','',order+name),input); box.append(row);
  input.onchange=async()=>{
   const next=input.checked?[...chosen,value]:chosen.filter(v=>v!==value);
   box.disabled=true;
   if(!await saveSetting(key,next.join(',')))input.checked=chosen.includes(value);
   box.disabled=false;
  };
 }
 root.append(box);
}
function localPhotos() {
 return (state.wallpapers||[]).filter(w=>w.kind==='photo' && w.id!=='photo:bingrotation');
}
function saverDuration(root,key,video) {
 const holder=el('div','halo-inline halo-timing'), seconds=state.halo[key];
 const n=el('input'), confirm=el('button','halo-action',H('confirm'));
 n.type='number'; n.inputMode='numeric'; n.min='1'; n.max='3600'; n.required=true;
 n.value=String(seconds||30); n.style.width='86px'; n.dataset.haloKey=key;
 n.setAttribute('aria-label',H('saverDuration'));
 holder.append(el('span','',H('saverDuration')));
 if(video){
  const mode=el('select');
  mode.setAttribute('aria-label',H('saverDuration'));
  mode.append(new Option(H('playToEnd'),'end'),new Option(H('fixedDuration'),'fixed'));
  mode.value=seconds===0?'end':'fixed';
  mode.onchange=()=>{n.hidden=mode.value==='end';}; mode.onchange();
  holder.append(mode);
 }
 confirm.onclick=async()=>{
  if(!n.hidden&&!n.reportValidity())return;
  confirm.disabled=true;
  try { await saveSetting(key,n.hidden?'0':n.value); } finally { confirm.disabled=false; }
 };
 holder.append(n,confirm); root.append(holder);
}
function renderSaverOptions(root) {
 const mode=state.screensaver;
 if(mode==='videos'||(!lite&&mode==='aerial'))root.append(settingRow('saverSound','saver_sound'));
 if(mode==='bing_online')return saverDuration(root,'saverOnlinePhotoSeconds',false);
 if(mode==='aerial'&&!lite)return saverDuration(root,'saverOnlineVideoSeconds',true);
 if(mode!=='photos'&&mode!=='videos')return;
 const video=mode==='videos', prefix=video?'saverVideo':'saverPhoto';
 const items=video?(state.videos||[]):localPhotos();
 if(!items.length){root.append(el('p','halo-row halo-note',t(video?'videos_empty':'empty_photos')));return;}
 const enabled=state.halo[prefix+'Subset'], key=prefix+'Ids';
 const saved=new Set(state.halo[key]||[]);
 const chosen=items.filter(item=>saved.has(item.id)).map(item=>item.id);
 if(!chosen.length)chosen.push(items[0].id);
 const modeRow=el('label','halo-row'), select=el('select');
 select.append(new Option(H('saverAll'),'all'),new Option(H('saverSubset'),'subset'));
 select.value=enabled?'subset':'all'; select.dataset.haloKey=key;
 modeRow.append(el('span','',H('saverMode')),select); root.append(modeRow);
 select.onchange=async()=>{
  select.disabled=true;
  if(!await saveSetting(key,select.value==='all'?'all':JSON.stringify(chosen)))select.value=enabled?'subset':'all';
  select.disabled=false;
 };
 if(enabled){
  const list=el('fieldset','halo-choice-list');
  list.append(el('legend','',H(video?'localVideos':'localPhotos')));
  for(const [index,item] of items.entries()){
   const row=el('label','halo-row'), input=el('input');
   input.type='checkbox';input.checked=chosen.includes(item.id);
   input.disabled=input.checked&&chosen.length===1;
   if(!video){
    const image=el('img');image.alt='';image.width=64;image.height=40;image.loading='lazy';
    image.style.cssText='object-fit:cover;border-radius:7px;margin-right:10px';
    image.src=base+'thumb/'+encodeURIComponent(item.id)+'?v='+(item.version||0);row.append(image);
   }
   const title=el('span','',video?item.name:(item.title||H('localPhotos'))+' '+(index+1));
   title.style.cssText='flex:1;overflow-wrap:anywhere'; row.append(title,input);list.append(row);
   input.onchange=async()=>{
    const next=input.checked?[...chosen,item.id]:chosen.filter(id=>id!==item.id);
    list.disabled=true;
    if(!next.length||!await saveSetting(key,JSON.stringify(next)))input.checked=chosen.includes(item.id);
    list.disabled=false;
   };
  }
  root.append(list);
 }
 if(!enabled||chosen.length>1)saverDuration(root,prefix+'Seconds',video);
}
let settingsStamp='';function renderSettings(){if(!state||!state.halo)return;apkBuild.textContent=H('updateApkCurrent')+': Halo TV '+(state.halo.version||'')+' · '+(state.halo.edition||(lite?'Lite':''));const stamp=String(state.videoEnabled)+JSON.stringify(state.halo)+state.screensaver+JSON.stringify([state.videos,localPhotos().map(w=>[w.id,w.version])])+((tab==='island')?JSON.stringify((state.apps||[]).map(a=>[a.key,a.label])):'');if(stamp===settingsStamp)return;settingsStamp=stamp;for(const [id,defs] of Object.entries(fields)){const root=settingRoots[id];if(id==='live'){root.hidden=lite||!state.videoEnabled;if(root.hidden)continue;}root.querySelectorAll('.halo-row, .halo-profile-link, .halo-choice-list, .halo-timing, .settings-group-title').forEach(n=>n.remove());for(const f of defs){if(id==='island'&&f[0]!=='islandEnabled'&&!state.halo.islandEnabled)continue;if(id==='saver'&&((f[0]==='screensaverClock'&&!['desktop_resume','photos','videos','bing_online','aerial'].includes(state.screensaver))||(f[0]==='screensaverCaption'&&!['desktop_resume','photos','videos','bing_online','aerial'].includes(state.screensaver))||(f[0]==='screensaverMinutes'&&state.screensaver==='system')||(f[0].startsWith('flipClock')&&state.screensaver!=='flip_clock')))continue;
 const key=f[0], current=state.halo[key];
 if(key==='clockMaterial'&&(lite||!['glass','frosted'].includes(current)))continue;
 if((key==='clockLight'&&!current)||(key==='clockSizeMode'&&state.halo.clockPosition===3)||
    (!state.halo.showHomeTime&&['clockSizeMode','clockHours'].includes(key))||
    (key==='showLunarDate'&&!state.halo.showHomeDate&&!current))continue;
 const titleKey={homeLayout:'dockTitle',clockTextColor:'appearanceGroup',settingsIconVisibility:'shortcutsGroup',showHomeTime:'infoGroup'}[f[0]];
 if(titleKey && I18N[LANG]['halo_'+titleKey])root.append(el('h2','settings-group-title',H(titleKey)));
 const available={homeColumns:Number(state.halo.iconShape)>0?[4,5,6,7,8,9,10]:[4,5,6,7,8],uiSounds:['crystal','bounce','mix','air','wave','tv','off'],clockTextColor:[3,0,2],settingsIconVisibility:[0,1]}[key];
 if(available)root.append(settingRow(key,f[1],f[2].filter(([v])=>available.includes(v)||v===current)));
 else if(key==='flipClock24Hour'||key==='wallpaperAlwaysMoves'){
   const row=settingRow(key,f[1],[opt('auto','auto'),...(f[2]||[opt(true,'playAlways'),opt(false,'playStill')])]);
   if(key==='flipClock24Hour'?state.halo.flipFollows:state.halo.smartPlayback)row.querySelector('select').value='auto';
   root.append(row);
 }else root.append(settingRow(...f));
}
 if(id==='saver')renderSaverOptions(root);
 if(id==='live'&&!lite&&state.videos?.length)rotation(root,'localVideo');
 if(id==='desktop')choiceList(root,'desktopShortcuts','shortcutSlots',state.halo.shortcutOptions||[],3);
 if(id==='clock')root.append(el('p','halo-row halo-note',H('capacityHint')));
 if(id==='island')root.append(el('p','halo-row halo-note',H('islandInfo')));
 if(id==='island' && state.halo.islandEnabled){

  if(state.halo.islandMusic){
   const apps=new Map((state.apps||[]).filter(a=>!a.source && a.key!=='app.halotv.launcher').map(a=>[a.key,a.label]));
   for(const key of state.halo.islandPackages||[])if(!apps.has(key))apps.set(key,key);
   choiceList(root,'islandPackages','islandPackages',apps,Infinity);
  }
 }
}}
// The original family form predates HaloTV quizzes and elders' independent app list.
renderKids=()=>{};
let familyKind='kids',familyStamp='',familyDirty=false;const familyRoot=card('family');familyRoot.oninput=()=>{familyDirty=true;};page('family').append(familyRoot);
let authResolve=null;
const engineCloseSheet=closeSheet,engineOpenSheet=openSheet;
function stopSheetMedia(){document.querySelectorAll('#sheetBody video').forEach(v=>{v.pause();v.removeAttribute('src');v.load();});}
openSheet=function(build){stopSheetMedia();engineOpenSheet(build);};
closeSheet=function(){stopSheetMedia();if(authResolve){authResolve(false);authResolve=null;}engineCloseSheet();};
async function authorize(){if(!state){try{take(await readWithDeadline(signal=>api('api/state',null,signal)));}catch(e){toast(H('failed'),true);return false;}}if(!state.kids.pinSet){toast(H('needPin'),true);return false;}return new Promise(resolve=>{authResolve=resolve;openSheet(body=>{body.append(el('h2','',H('authorize')));const form=el('form','halo-pin-form');const input=el('input');input.type='password';input.autocomplete='off';input.maxLength=4;input.setAttribute('aria-label',H('authorize'));input.inputMode=state.kids.pinArrows?'text':'numeric';input.readOnly=state.kids.pinArrows;form.append(input);if(state.kids.pinArrows){const arrows=el('div','halo-actions');for(const[code,label]of [['U','up'],['D','down'],['L','directionLeft'],['R','directionRight']]){const b=el('button','halo-action secondary',H(label));b.type='button';b.onclick=()=>{if(input.value.length<4)input.value+=code;};arrows.append(b);}form.append(arrows);}const verify=el('button','halo-action',H('verify'));verify.type='submit';form.append(verify);form.onsubmit=async e=>{e.preventDefault();if(input.value.length!==4)return;verify.disabled=true;try{await kidsUnlock(input.value);if(kidsPin){authResolve=null;engineCloseSheet();resolve(true);}else input.value='';}finally{verify.disabled=false;}};body.append(form);const cancel=el('button','halo-action secondary',t('cancel'));cancel.onclick=()=>closeSheet();body.append(cancel);setTimeout(()=>{if(!input.readOnly)input.focus();},200);});});}
// The editor and its answers are loaded only when a parent opens this page.
let parentEditor = null, parentScript = null, parentVisit = 0;
function closeParentQuiz() {
 parentVisit++;
 if (parentEditor) parentEditor.close();
 page('parentQuiz').replaceChildren();
}
async function openParentQuiz() {
 const visit = ++parentVisit;
 const root = page('parentQuiz');
 root.replaceChildren(el('p','halo-note',H('loading')));
 try {
  if (!parentScript) parentScript = new Promise((resolve, reject) => {
   const script = document.createElement('script');
   script.src = base + 'parent-quiz.js';
   script.onload = resolve;
   script.onerror = () => { parentScript = null; script.remove(); reject(new Error('load')); };
   document.head.append(script);
  });
  await parentScript;
  if (visit !== parentVisit || tab !== 'parentQuiz') return;
  if (!parentEditor) parentEditor = window.haloParentQuestions({
   root, el, H, t, lang: LANG, api, toast, authorize, hasPin: () => !!kidsPin,
   pinSet: () => !!state?.kids?.pinSet
  });
  parentEditor.open();
 } catch (error) {
  if (visit !== parentVisit) return;
  const retry = el('button','halo-action',H('retry'));
  retry.onclick = openParentQuiz;
  root.replaceChildren(retry);
 }
}
let voiceImportBusy = false;
function voiceImportRow() {
 const row = el('button', 'halo-route');
 row.type = 'button';
 row.dataset.action = 'import-voice';
 const text = el('span', 'halo-route-text');
 text.append(el('b', '', H('voiceImport')), el('small', '', H('voiceHelp')));
 row.append(icon('upload'), text, icon('next'));
 row.lastChild.classList.add('halo-chevron');
 row.onclick = async () => {
  if (voiceImportBusy) { toast(H('voiceBusy'), true); return; }
  if (!kidsPin && !await authorize()) return;
  openSheet(body => {
   const picker = el('input');
   picker.type = 'file';
   picker.hidden = true;
   // iOS Files may classify a .bin as generic data. Validate the name after selection.
   const choose = el('button', 'halo-action', H('voiceChoose'));
   choose.type = 'button';
   choose.onclick = () => picker.click();
   const status = el('p', 'halo-note');
   status.setAttribute('role', 'status');
   body.append(el('h2', '', H('voiceImport')), el('p', 'halo-note', H('voiceLimit')), picker, choose, status);
   picker.onchange = async () => {
    const file = picker.files[0];
    picker.value = '';
    if (!file || voiceImportBusy) return;
    if (!/\.bin$/i.test(file.name) || !file.size || file.size > 25 * 1024 * 1024) {
     toast(H('voiceLimit'), true);
     return;
    }
    voiceImportBusy = choose.disabled = true;
    const progress = n => { status.textContent = H('voiceImport') + ' ' + n + '%'; };
    progress(0);
    try {
     const reply = await mediaRequest('api/kids/voice-pack.bin', file, 'application/octet-stream', progress,
      () => { status.textContent = t('media_processing'); });
     if (reply.kidsLocked) {
      status.textContent = t('kids_need_pin');
      kidsRefused(reply);
      if (choose.isConnected) closeSheet();
      return;
     }
     status.textContent = H(reply.saved ? 'voiceDone' : reply.reason === 'busy' ? 'voiceBusy' : 'voiceInvalid');
     toast(status.textContent, !reply.saved);
    } catch (error) {
     status.textContent = H(error.message === 'too_large' ? 'voiceLimit' : 'voiceUnknown');
     toast(status.textContent, true);
    } finally {
     voiceImportBusy = choose.disabled = false;
    }
   };
  });
 };
 return row;
}
function numberField(root,label,value,max=1440){const row=el('label','halo-row');row.append(el('span','',H(label)));const input=el('input');input.type='number';input.min='0';input.max=String(max);input.step='1';input.value=String(value);row.append(input);root.append(row);return input;}
function renderFamily(force){if(!state)return;const k=state.kids||{};const stamp=JSON.stringify(k)+familyKind+!!kidsPin;if(!force&&(stamp===familyStamp||familyDirty))return;if(familyRoot.contains(document.activeElement)&&!force)return;familyDirty=false;familyStamp=stamp;familyRoot.replaceChildren();const help=el('details','halo-help');help.append(el('summary','',H('rulesHint')),el('p','',H('familyNote')));
 const tabs=el('div','halo-actions family-tabs');for(const kind of ['kids','elders']){const b=el('button','halo-action'+(familyKind===kind?'':' secondary'),H(kind));b.onclick=()=>{familyKind=kind;renderFamily(true);};tabs.append(b);}familyRoot.append(tabs,familySummary(k),help);
 if (familyKind === 'kids') familyRoot.append(group(routeRow('parentQuiz','parentQuiz','parentQuizHint','parentQuiz'),voiceImportRow()));
 const kidsActive = k.active && k.kind === 'kids';
 const needsPin = familyKind === 'kids' || kidsActive;
 const info = el('p', '', H(k.active ? 'active' : 'inactive') + (k.active ? ' · ' + H(k.kind) : ''));
 familyRoot.append(info);
 if (needsPin) {
  const auth = el('button', 'halo-action secondary', H('authorize'));
  auth.onclick = authorize;
  familyRoot.append(auth);
  if (!k.pinSet) familyRoot.append(el('p', 'halo-note', H('needPin')));
 }
 const form = el('form');
 const values = {};
 const familySelect = (label, choices, current) => {
  const row = el('label', 'halo-row');
  row.append(el('span', '', H(label)));
  const input = el('select');
  for (const [value, text] of choices) {
   const item = el('option', '', text);
   item.value = String(value);
   input.append(item);
  }
  input.value = String(current);
  row.append(input);
  form.append(row);
  return input;
 };
 if (familyKind === 'kids') {
  values.block = familySelect('filterApps', [[1, H('filterOn')], [0, H('filterOff')]],
   (k.kidsBlockOthers ?? k.blockOthers) ? 1 : 0);
  form.append(el('p', 'halo-note', t(k.guard ? 'ks_block_sub' : 'ks_block_noguard')));
  values.weekday = numberField(form, 'weekdays', k.weekdayMinutes || 0);
  values.weekend = numberField(form, 'weekends', k.weekendMinutes || 0);
  const timeRow = el('label', 'halo-row');
  timeRow.append(el('span', '', H('end')));
  values.end = el('input');
  values.end.type = 'time';
  values.end.value = k.endMinute ? minClock(k.endMinute).padStart(5, '0') : '';
  timeRow.append(values.end);
  form.append(timeRow);

  const actionRow = el('label', 'halo-row');
  const action = el('select');
  for (const [value, label] of [['1', 'sessionQuiz'], ['0', 'sessionRest']]) {
   const option = el('option', '', H(label));
   option.value = value;
   action.append(option);
  }
  action.value = k.breakRequiresQuiz === false ? '0' : '1';
  values.breakRequiresQuiz = action;
  actionRow.append(el('span', '', H('sessionAction')), action);
  form.append(actionRow);
  values.breakEvery = numberField(form, 'every', k.breakEvery || 0);
  values.breakMinutes = numberField(form, 'restMinutes', k.breakMinutes ?? 5, 120);
  values.quizRewardMax = numberField(form, 'reward', k.quizRewardMax || 10, 120);
  values.quizRewardMax.min = '1';
  values.quizRewardMax.required = true;

  const quizFields = [values.quizRewardMax];
  if (k.quizQuestionCount !== undefined && k.quizPassCount !== undefined) {
   const options = Array.from({length: 10}, (_, i) => [i + 1, String(i + 1)]);
   const questions = values.quizQuestionCount = familySelect('quizQuestionCount', options, k.quizQuestionCount);
   const pass = values.quizPassCount = familySelect('quizPassCount', options, k.quizPassCount);
   quizFields.push(questions, pass);
   function updatePassLimit() {
    const limit = Number(questions.value);
    const selected = Math.min(Number(pass.value), limit);
    for (const option of pass.options) option.hidden = option.disabled = Number(option.value) > limit;
    pass.value = String(selected);
   }
   questions.addEventListener('change', updatePassLimit);
   updatePassLimit();
  }

  let sessionAction = action.value;
  let dailyLimit = k.quizDailyLimit ?? -1;
  const limitInput = el('input');
  limitInput.type = 'hidden';
  values.quizDailyLimit = limitInput;
  const editLimit = el('button', 'halo-row halo-quiz-limit-row');
  editLimit.type = 'button';
  const limitLabel = el('span', '', H('quizDailyLimit'));
  const limitValue = el('span');
  editLimit.append(limitLabel, limitValue);
  form.append(editLimit);
  const quizHelp = el('p', 'halo-note', H('quizRulesHelp'));
  form.append(quizHelp);

  function editDailyLimit() {
   const picker = el('dialog', 'halo-quiz-limit-dialog');
   picker.append(el('h3', '', H('quizDailyLimit')));
   const choices = el('select');
   choices.setAttribute('aria-label', H('quizDailyLimit'));
   for (const n of [1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 0]) {
    const item = el('option', '', n ? String(n) : t('ks_nolimit'));
    item.value = String(n);
    choices.append(item);
   }
   choices.value = String(dailyLimit < 0 ? 3 : dailyLimit);
   picker.append(choices);
   const buttons = el('div', 'halo-actions');
   const cancel = el('button', 'halo-action secondary', t('cancel'));
   const confirm = el('button', 'halo-action', H('confirm'));
   cancel.type = confirm.type = 'button';
   const dismiss = () => picker.remove();
   cancel.onclick = dismiss;
   confirm.onclick = () => {
    familyDirty = true;
    sessionAction = '1';
    action.value = sessionAction;
    dailyLimit = Number(choices.value);
    showSessionFields();
    dismiss();
   };
   picker.addEventListener('cancel', dismiss);
   buttons.append(cancel, confirm);
   picker.append(buttons);
   form.append(picker);
   if (typeof picker.showModal === 'function') picker.showModal();
   else picker.setAttribute('open', '');
  }

  function showSessionFields() {
   const quiz = sessionAction === '1';
   values.breakEvery.parentElement.firstElementChild.textContent = H(quiz ? 'every' : 'sessionMinutes');
   for (const input of quizFields) {
    input.disabled = !quiz;
    input.parentElement.style.display = quiz ? '' : 'none';
   }
   quizHelp.hidden = !quiz;
   values.breakMinutes.disabled = quiz;
   values.breakMinutes.parentElement.style.display = quiz ? 'none' : '';
   editLimit.style.display = quiz ? '' : 'none';
   limitValue.textContent = (dailyLimit > 0 ? String(dailyLimit) : t('ks_nolimit')) + ' ';
   limitValue.insertAdjacentHTML('beforeend', '<svg width="13" height="13" viewBox="0 0 256 256" aria-hidden="true" fill="currentColor"><use href="#ph-caret-right"></use></svg>');
   limitInput.value = String(dailyLimit);
   limitInput.disabled = !quiz || dailyLimit < 0;
  }
  editLimit.onclick = editDailyLimit;
  action.addEventListener('change', () => {
   if (action.value === '1') {
    action.value = sessionAction;
    editDailyLimit();
   } else {
    sessionAction = '0';
    showSessionFields();
   }
  });
  showSessionFields();
 } else {
  values.elderReminderMinutes = numberField(form, 'reminder', k.elderReminderMinutes || 0);
 }
 const elders = familyKind === 'elders';
 const desktopLocked = elders && k.desktopLock;
 if (!elders) {
  const stage = k.quizStage || '';
  const stages=Array.isArray(k.quizStages)?k.quizStages:[];
  values.quizStage = familySelect('stage',stage ? stages : [['',H('pick')],...stages], stage);
  const subjects=Array.isArray(k.quizSubjects)?k.quizSubjects:[];
  values.quizSubject = familySelect('subject', subjects, k.quizSubject || 0);
  const updateSubjects = () => {
   const grade = Number(values.quizStage.value);
   const english = [3,4,6,7,8].includes(grade);
   const subject = values.quizSubject;
   const selected = !english && subject.value === '2' ? '0' : subject.value;
   subject.textContent = '';
   for (const [value, text] of subjects) {
    if (!english && Number(value) === 2) continue;
    const item = el('option', '', text);
    item.value = String(value);
    subject.append(item);
   }
   subject.value = selected;
  };
  values.quizStage.addEventListener('change', updateSubjects);
  updateSubjects();
 }

 if (elders) values.desktopLock = familySelect('desktopLock', [[0, H('desktopLockOff')], [1, H('desktopLockOn')]], k.desktopLock ? 1 : 0);
 if (!desktopLocked) {
  values.dockColumns = familySelect('dockCount', [[4, '4'], [5, '5'], [6, '6']],
   (elders ? k.eldersDockColumns : k.kidsDockColumns) || 4);
  if (elders) values.followApp = familySelect('wallpapers', [[1, H(k.petDefault ? 'petWallpaper' : 'followApp')], [0, H('mainWallpaper')]], k.followApp === false ? 0 : 1);
 }
 form.append(el('h2','halo-online-title',H('allowed')));const checks=el('div','halo-checks');const selected=new Set((familyKind==='kids'?k.kidsAllowed:k.eldersAllowed)||[]);for(const item of k.candidates||[]){const l=el('label');const check=el('input');check.type='checkbox';check.value=item.key;check.checked=selected.has(item.key);check.disabled=desktopLocked;l.append(check,el('span','',item.label));checks.append(l);}form.append(checks);
 const editingKind = familyKind;
 const autoRow = el('label','halo-row family-startup');
 const startup = el('input','switch');
 startup.type = 'checkbox';
 startup.name = 'startup';
 startup.checked = k.startupKind === editingKind;
 autoRow.append(el('span','',H('startup')),startup);
 form.append(autoRow,el('p','halo-note',H('startupHint')));
 let savingFamily = false;
 async function config(enter) {
  if (savingFamily) return;
  savingFamily = true;
  submit.disabled = enterButton.disabled = true;
  try { await submitFamily(enter); }
  finally { savingFamily = false; submit.disabled = enterButton.disabled = false; }
 }
 async function submitFamily(enter) {
  if (startup.checked && !checks.querySelector('input:checked') && !desktopLocked) {
   toast(H('pickFirst'),true);
   return;
  }
  const replaceKids = startup.checked && elders && k.startupKind === 'kids';
  if ((needsPin || replaceKids) && !kidsPin && !await authorize()) return;
  if (familyKind !== editingKind || !form.isConnected) return;
  if (!form.reportValidity()) return;
  const body = {
   editOnly: enter ? '0' : '1', kind: editingKind,
   allowed: [...checks.querySelectorAll('input:checked')].map(input => input.value).join('\n'),
   enabled: enter || k.enabled ? '1' : '0'
  };
  // An unrelated save must never undo another profile's boot choice.
  if (startup.checked !== (k.startupKind === editingKind)) body.startup = startup.checked ? '1' : '0';
  if (desktopLocked) delete body.allowed;
  for (const [key, input] of Object.entries(values)) {
   if (input.disabled || key === 'quizStage' && input.value === '') continue;
   if (key === 'end') {
    body.end = input.value ? String(Number(input.value.slice(0, 2)) * 60 + Number(input.value.slice(3))) : '0';
   } else body[key] = input.value;
  }
  if (await save('api/kids/config', body)) {
   if (enter) await save('api/kids/start', {});
   if (familyKind === editingKind && form.isConnected) renderFamily(true);
  }
 }
 const actions = el('div', 'halo-actions');
 const submit = el('button', 'halo-action', H('saveRules'));
 submit.type = 'submit';
 form.onsubmit = e => { e.preventDefault(); config(false); };
 actions.append(submit);
 const enterButton = el('button', 'halo-action secondary', H('enter'));
 enterButton.type = 'button';
 enterButton.onclick = () => config(true);
 actions.append(enterButton);
 if (k.active) {
  const leave = el('button', 'halo-action secondary', H('leave'));
  leave.type = 'button';
  leave.onclick = async () => {
   if (kidsActive && !kidsPin && !await authorize()) return;
   await save('api/kids/leave', {});
  };
  actions.append(leave);
 }
 form.append(actions);
 familyRoot.append(form);
}

function rotation(root,type){const holder=el('div','halo-inline halo-timing');const label=H(type.startsWith('local')?type+'Time':'rotation');holder.append(el('span','',label));const select=el('select');select.setAttribute('aria-label',label);const key=type+'Minutes';select.dataset.haloKey=key;for(const [v,k]of [[0,'never'],[1440,'daily'],[-1,'onHome'],['custom','custom']]){const o=el('option','',H(k));o.value=String(v);select.append(o);}const current=state.halo[key];select.value=[0,1440,-1].includes(current)?String(current):'custom';const n=el('input');n.type='number';n.min='1';n.max='10080';n.required=true;n.setAttribute('aria-label',H('min'));n.value=String(current>0?current:60);n.style.width='90px';n.hidden=select.value!=='custom';select.onchange=()=>n.hidden=select.value!=='custom';const b=el('button','halo-action',H('confirm'));b.onclick=async()=>{if(select.value==='custom'&&!n.reportValidity())return;b.disabled=true;await saveSetting(key,select.value==='custom'?n.value:select.value);b.disabled=false;};holder.append(select,n,b);root.append(holder);}
async function loadGallery(){const generation=++galleryGeneration;galleryHost.replaceChildren(el('p','',H('loading')));try{let data;if(galleryType==='bing')data=await api('api/halo/bing?page='+galleryPage+'&category='+encodeURIComponent(category));else{if(!allVideos.length)allVideos=(await api('api/halo/videos')).items;const filtered=allVideos.filter(v=>!category||v.category===category);data={items:filtered.slice(galleryPage*24,galleryPage*24+24),total:filtered.length,categories:[...new Set(allVideos.map(v=>v.category))]};}if(generation!==galleryGeneration||tab!=='gallery')return;galleryHost.replaceChildren();galleryHost.append(el('p','halo-note',H(galleryType==='bing'?'bingNotice':'videoNotice')));if(!lite)rotation(galleryHost,galleryType);const filters=el('div','halo-actions');const select=el('select');const option=el('option','',H('all'));option.value='';select.append(option);for(const c of data.categories||[]){if(!c)continue;const o=el('option','',c);o.value=c;select.append(o);}select.value=category;select.onchange=()=>{category=select.value;galleryPage=0;loadGallery();};filters.append(select);galleryHost.append(filters);const grid=el('div','halo-gallery');for(const item of data.items){const b=el('button');const image=el('img');image.loading='lazy';image.decoding='async';image.src=item.thumbnail||item.preview;image.alt='';b.append(image,el('span','',item.title||item.label));b.onclick=()=>previewOnline(item,galleryType);grid.append(b);}galleryHost.append(grid);if(!data.items.length)galleryHost.append(el('p','',H('noItems')));const actions=el('div','halo-actions');for(const [delta,key]of [[-1,'prev'],[1,'next']]){const b=el('button','halo-action secondary',H(key));b.disabled=delta<0?galleryPage===0:(galleryPage+1)*24>=data.total;b.onclick=()=>{galleryPage+=delta;loadGallery();};actions.append(b);}galleryHost.append(actions);}catch(e){if(generation!==galleryGeneration)return;const retry=el('button','halo-action secondary',H('retry'));retry.onclick=loadGallery;galleryHost.replaceChildren(retry);}}
async function previewOnline(item,type){openSheet(body=>{body.append(el('h2','',item.title||item.label));const img=el('img','halo-preview');img.src=item.thumbnail||item.preview;img.alt=item.title||item.label;body.append(img,el('p','foot',item.credit||H('videoNotice')));const actions=el('div','halo-actions');const button=(label,fn)=>{const b=el('button','halo-action',H(label));b.onclick=async()=>{b.disabled=true;await fn();b.disabled=false;};actions.append(b);};if(type==='bing'){button('preview',async()=>{try{const original=await api('api/halo/bing/original?date='+item.date);if(img.isConnected)img.src=original.url;}catch(e){toast(H('retry'),true);}});button('apply',()=>save('api/halo/bing/apply',{date:item.date}));}else {button('preview',async()=>{const existing=body.querySelector('video.halo-preview');if(existing){await existing.play().catch(()=>{});return;}const video=el('video','halo-preview');video.controls=true;video.preload='none';video.playsInline=true;video.muted=true;video.src=item.url;img.replaceWith(video);await video.play().catch(()=>{});});button('useVideo',()=>save('api/halo/video',{id:item.id}));}body.append(actions);});}

const galleryHost=el('div');page('gallery').append(galleryHost);let galleryGeneration=0,galleryType='',galleryPage=0,category='',allVideos=[];
function onlineRow(type) {
 const row=routeRow('gallery',type==='bing'?'imageLibrary':'movieLibrary',null,type==='bing'?'looks':'live');
 row.dataset.library=type;
 row.onclick=()=>{
  if(type==='video' && state?.halo?.onlineVideoEnabled===false) { toast(H('onlineVideoOff'),true); return; }
  galleryType=type;galleryPage=0;category='';show('gallery');
 };
 return row;
}
const localPhotoRoot=card('localPhotos');const localPhotoGrid=el('div','grid');localPhotoRoot.append(localPhotoGrid);page('static').append(localPhotoRoot);
const saverTitle=$('#ss').previousElementSibling;saverTitle.hidden=true;page('saver').prepend($('#ss'));page('saver').append($('#ssFoot'));$('#ssTimeBox').hidden=true;
const bingButton=$('#ss [data-mode="photos"]').cloneNode(true);
bingButton.dataset.mode='bing_online';
bingButton.querySelector('.txt').replaceChildren(el('span','',H('onlineImages')));
$('#ss').append(bingButton);
if(lite){
 $('#ss [data-mode="aerial"]').remove();
 const hint=$('#ss [data-mode="desktop_resume"] .sub');
 hint.dataset.i18n='hint_desktop_resume_lite';
 hint.textContent=t(hint.dataset.i18n);
}
for(const[mode,label]of [['aerial','onlineVideo'],['photos','localPhotos'],['videos','localVideos']]){
 const b=$('#ss [data-mode="'+mode+'"]');if(b)b.querySelector('.txt>span').textContent=H(label);
}
document.querySelectorAll('#ss [data-mode]').forEach(b=>b.onclick=()=>save('api/screensaver',{mode:b.dataset.mode}));
const videoDesktop = card('videoWallpaper');
function renderVideoDesktop() {
 if(lite)return;
 videoDesktop.replaceChildren(el('h2','',H('videoWallpaper')));
 if(!state.videoEnabled) {
  videoDesktop.append(el('p','hint',H('onlineVideoOff')));
  return;
 }
 function choice(id, label) {
  const button=el('button','halo-route');
  button.type='button';
  button.append(icon('live'),el('span','halo-route-text',label));
  button.setAttribute('aria-pressed',String(id===state.selected));
  if(id===state.selected)button.append(icon('check'));
  button.onclick=()=>id==='aerial:live'?save('api/halo/video',{id:''}):save('api/wallpaper',{id});
  videoDesktop.append(button);
 }
 choice('aerial:live',H('onlineMix'));
 const local=(state.videos||[]).filter(v=>v.playable!==false);
 if(local.length>1)choice('videos:mine',H('localMix'));
 for(const film of local)choice('video:'+film.id,film.name);
}
if(!lite)page('live').append(videoDesktop);
page('live').append($('#videos'));
$('#videos h2').textContent=H('localVideos');
// Browse online items only in their corresponding wallpaper section.
page('static').prepend(group(onlineRow('bing')));
if(!lite)page('live').prepend(group(onlineRow('video')));
const receiptPhoto=mediaUploadPanel('photo', () => { show('static'); refresh(); });
const receiptVideo=mediaUploadPanel('video', () => { show('live'); refresh(); });
page('looks').append(receiptPhoto,receiptVideo);
const apkCard = card();
apkCard.classList.add('halo-apk-card');
const apkForm = el('form');
const apkInput = el('input');
apkInput.type = 'file';
// WebKit can disable APKs in Files when the device has no registered APK type.
const applePicker = /iPhone|iPad|iPod/.test(navigator.userAgent) ||
 (/Mac/.test(navigator.platform || '') && navigator.maxTouchPoints > 1);
if (!applePicker) apkInput.accept = '.apk,application/vnd.android.package-archive';
apkInput.required = true;
apkInput.setAttribute('aria-label', H('updateApk'));
const apkSend = el('button','halo-action',H('updateApkSend'));
apkSend.type = 'submit';
const apkStatus = el('p','halo-note');
apkStatus.setAttribute('role','status');
apkForm.append(apkInput, apkSend);
const apkBuild = el('p','halo-note');
const apkHelp=el('p','',H('updateApkHelp'));if (applePicker) apkHelp.append(' ' + H('updateApkFile'));
apkCard.append(apkBuild,apkHelp,apkForm,apkStatus);
function apkIssue(file) {
 if (!/\.apk$/i.test(file.name || '')) return 'updateApkFile';
 if (file.size < 1 || file.size > 64 * 1024 * 1024) return 'updateApkSize';
 return '';
}
apkInput.onchange = () => {
 const file = apkInput.files[0];
 const issue = file && apkIssue(file);
 apkStatus.textContent = issue ? H(issue) : '';
};
page('updateApk').append(apkCard);
const apkResults = {
 ready:'updateApkReady', busy:'updateApkBusy', invalid_size:'updateApkSize',
 no_space:'updateApkSpace', wrong_app:'updateApkWrong', wrong_signature:'updateApkSignature', signature_unavailable:'updateApkSignatureRead', installed_signature_mismatch:'updateApkInstalledSignature',
 wrong_variant:'updateApkVariant', not_newer:'updateApkOlder', unsupported:'updateApkUnsupported',
 restricted:'updateApkRestricted'
};
apkForm.onsubmit = async event => {
 event.preventDefault();
 const file = apkInput.files[0];
 if (!file) return;
 const issue = apkIssue(file);
 if (issue) {
  apkStatus.textContent = H(issue);
  return;
 }
 apkInput.disabled = apkSend.disabled = true;
 apkStatus.textContent = H('updateApkSending');
 try {
  const response = await fetch(base + 'api/halo/update-apk', {
   method:'POST',
   headers:{'Content-Type':'application/vnd.android.package-archive', 'X-Halo-Update':'1'},
   body:file
  });
  if (!response.ok && noteUncertain(response)) {
   apkStatus.textContent = t('request_outcome_unknown');
   return;
  }
  const {result} = await response.json();
  apkStatus.textContent = H(apkResults[result] || 'updateApkFailed');
  if (result === 'ready') apkForm.reset();
 } catch (_) {
  apkStatus.textContent = H('updateApkFailed');
 } finally {
  apkInput.disabled = apkSend.disabled = false;
 }
};
const donation = card();
donation.classList.add('halo-donation');
const donationTitle = el('div', 'halo-donation-title');
donationTitle.append(icon('donate'), el('h2', '', H('donateTitle')));
donation.append(donationTitle, el('p', 'halo-donation-intro', H('donateText')), el('h3', '', H('wechatPay')));
// Keep the scan field directly long-pressable; both links serve the unmodified poster.
const paymentCode = el('img', 'halo-payment-qr');
paymentCode.src = base + 'api/halo/donate-wechat.png?art=appreciation';
paymentCode.alt = H('wechatPay');
paymentCode.loading = 'lazy';
const codeField = el('div', 'halo-code-field');
codeField.append(paymentCode);
const originalCode = el('a', 'halo-action secondary', H('qrOriginal'));
originalCode.href = base + 'api/halo/wechat-appreciation.jpg';
const saveCode = el('a', 'halo-action secondary', H('qrSave'));
saveCode.href = originalCode.href;
saveCode.download = 'HaloTV-WeChat-Appreciation.jpg';
const codeActions = el('div', 'halo-code-actions');
codeActions.append(originalCode, saveCode);
const inWeChat = /MicroMessenger/i.test(navigator.userAgent);
donation.append(codeField, el('p', 'halo-code-guide', H(inWeChat ? 'qrInWeChat' : 'qrInBrowser')), codeActions,
 el('p', 'halo-note', H('optional')));
page('donate').append(donation);
let previewAt=0,previewUrl='',previewPending=false;
async function refreshPreview(force = false) {
 if (previewPending || document.hidden || tab!=='dashboard' || (!force && Date.now() - previewAt < 30000)) return;
 previewPending = true;
 previewButton.setAttribute('aria-busy', 'true');
 try {
  const blob = await readWithDeadline(async signal => {
   const response = await fetch(base + 'api/halo/home-preview.jpg', {cache:'no-store', signal});
   if (!response.ok) throw Error('preview');
   return response.blob();
  }, 8000);
  const next = URL.createObjectURL(blob);
  if (previewUrl) URL.revokeObjectURL(previewUrl);
  previewUrl = next;
  preview.src = next;
  preview.hidden = false;
  previewState.hidden = true;
  previewAt = Date.now();
 } catch (e) {
  previewState.textContent = H('retry');
  previewState.hidden = false;
 } finally {
  previewPending = false;
  previewButton.removeAttribute('aria-busy');
 }
}
const linkedWeather=card();
const builtInGrid=el('div','grid');
const familyFiles=el('input');
familyFiles.type='file';familyFiles.accept='image/*';familyFiles.multiple=true;familyFiles.hidden=true;
const familyButton=el('button','halo-action family-upload',H('family_send'));
familyButton.type='button';
const familyMessage=el('p','hint',H('family_local'));
familyButton.onclick=()=>familyFiles.click();
familyFiles.onchange=async()=>{
 const files=Array.from(familyFiles.files);familyFiles.value='';
 if(!files.length||familyButton.disabled)return;
 if(files.length>10){familyMessage.textContent=H('family_local');return;}
 familyButton.disabled=true;
 let added=0;
 try{
  // Keep at most one photo body in the TV multipart parser at a time.
  for(let i=0;i<files.length;i++){
   const file=files[i];
   if(file.size>25*1024*1024)continue;
   familyMessage.textContent=t('media_processing')+' '+(i+1)+' / '+files.length;
   const body=new FormData();body.append('photo0',file,file.name);
   const next=await mediaRequest('api/family',body,null,()=>{},()=>{});
   canUploadMedia(next);
   added+=next.added;
  }
  familyMessage.textContent=t('media_saved_count',{n:added})+' · '+H('family_local')+
   (added<files.length?' '+t('media_not_saved',{n:files.length-added}):'');
 }catch(e){familyMessage.textContent=t('media_saved_count',{n:added})+' · '+t('media_photo_invalid')+' '+H('family_local');}
 finally{familyButton.disabled=false;}
};
page('builtins').append(builtInGrid,familyFiles,familyButton,familyMessage,linkedWeather);
function renderBuiltins(){
 const list=(state.wallpapers||[]).filter(w=>w.id==='auto'||w.kind==='builtin'||w.id.startsWith('land:')||w.id.startsWith('magic:'));
 builtInGrid.replaceChildren(...list.map(w=>window.card(w)));
 linkedWeather.hidden=typeof state.halo?.builtinWeather!=='boolean';
 if(!linkedWeather.hidden && !linkedWeather.contains(document.activeElement)){
  linkedWeather.replaceChildren(settingRow('magicFollowShape','magicFollowShape'),el('p','hint',H('magicShapeNote')),settingRow('builtinWeather','builtinWeather'),
   el('p','hint',H('weatherBlurb')));
 }
}
function renderPhotos(){
 localPhotoRoot.querySelector('.halo-timing')?.remove();
 if(localPhotos().length){rotation(localPhotoRoot,'localPhoto');localPhotoRoot.insertBefore(localPhotoRoot.lastChild,localPhotoGrid);}
 localPhotoGrid.replaceChildren();const photos=(state.wallpapers||[]).filter(w=>w.kind==='photo');for(const wp of photos)localPhotoGrid.append(window.card(wp));if(!photos.length)localPhotoGrid.append(el('p','empty',t('empty_photos')));}
const parents={inputPage:'home',desktop:'dashboard',clock:'dashboard',avatar:'dashboard',island:'dashboard',
 remote:'dashboard',looks:'dashboard',saver:'builtins',parentQuiz:'family',about:'dashboard',diagnostics:'dashboard',
 donate:'dashboard',gallery:'static',updateApk:'dashboard'};
function goBack() {
 if (!sheet.hidden) { closeSheet(); return; }
 if (tab === 'home' && arrView !== null) { arrView = null; renderArrange('back'); return; }
 const entry = history.state;
 if (entry?.halo === tab && pageIds.includes(entry.from)) {
  history.back();
  return;
 }
 // A direct QR link has no in-app predecessor.
 show(tab==='gallery'&&galleryType==='video'?'live':parents[tab] || 'dashboard', true);
}
// The phone, the assistant and QR links share a single router. A URL selects a
// view only. Commands, parental verification and uploads stay behind user input.
const bar = $('nav');
bar.replaceChildren();
bar.hidden=false;
bar.className='pocket-tabs';
document.body.classList.toggle('integrated',integrated);
const areas=[['dashboard','tvTab','inputPage'],['home','appTab','home'],['builtins','wallTab','looks'],['family','familyTab','family']];
for (const [id,key,symbol] of areas){
 const b=el('button'); b.type='button'; b.dataset.go=id;
 b.setAttribute('role','tab');
 b.append(icon(symbol),el('span','',H(key)));
 b.onclick=()=>{ if(!arrDragging)show(id); };
 bar.append(b);
}
const startPages=['dashboard','home','static','builtins','live','family'];
const wallpaperPages=['static','builtins','live'];
const sections=el('div','wall-modes');
for (const [id,key] of [['static','stillTab'],['builtins','magicTab'],['live',lite?'live':'movieTab']]){
 const b=el('button','',H(key)); b.type='button'; b.dataset.go=id;
 b.onclick=()=>show(id,true); sections.append(b);
}
if(integrated)main.prepend(bar);
const saverEntry=el('button','wall-saver',H('saverSettings'));
saverEntry.type='button';saverEntry.dataset.route='saver';saverEntry.onclick=()=>show('saver');
header.append(saverEntry);
const previewBox=el('div','pocket-screen');
previewButton.before(previewBox);
previewBox.append(previewButton);
const expandScreen=glyphButton('next',H('myDesktop'),()=>{
 if(!previewUrl){ refreshPreview(true);return; }
 openSheet(body=>{
  const shot=el('img','large-shot'); shot.src=previewUrl;shot.alt=H('myDesktop');
  const close=el('button','halo-action',H('back'));close.onclick=()=>closeSheet();
  body.append(shot,close);
 });
});
expandScreen.classList.add('expand-shot');
const expandIcon=expandScreen.querySelector('svg');
if(expandIcon){
 expandIcon.setAttribute('viewBox','0 0 24 24');
 expandIcon.innerHTML='<path fill="none" stroke="currentColor" stroke-linecap="round" stroke-linejoin="round" stroke-width="2" d="M3 9V4h5m8 0h5v5m0 6v5h-5M8 20H3v-5"/>';
}
previewBox.append(expandScreen);
const toolsHeader=group(routeRow('inputPage','inputPage','inputHint'));
page('home').prepend(toolsHeader);
function pocketRoute(next) {
 const root=startPages.includes(next);
 const wall=wallpaperPages.includes(next);
 const area=wall||['saver','gallery'].includes(next)?'builtins':
  ['family','parentQuiz'].includes(next)?'family':['home','inputPage'].includes(next)?'home':'dashboard';
 for (const b of bar.children)b.setAttribute('aria-selected',String(b.dataset.go===area));
 bar.hidden=!root;
 document.body.classList.toggle('pocket-root',root);
 if(root){
  if(!integrated)main.prepend(homeHeader);
  else homeHeader.hidden=true;
  if(wall){
   title.textContent=H('homeWallpapers');
   for(const b of sections.children)b.setAttribute('aria-pressed',String(b.dataset.go===next));
   page(next).prepend(sections);
  }
 }
 saverEntry.hidden=!wall;
 back.hidden=root && next!=='home';
 if(next==='family')title.textContent=H('family');
}
function updatePocket(){
 for(const [node,id,key] of values){
  const entry=fields[id]?.find(f=>f[0]===key);
  node.textContent=entry?.[2]?.find(o=>o[0]===state.halo?.[key])?.[1]||'';
 }
 if(tab==='home'){
  const inFolder=arrView!==null;
  back.hidden=!inFolder;
  toolsHeader.hidden=inFolder||editingOrder;
  if(!inFolder)title.textContent=H('appsTitle');
 }
}
// Keep only one picker for both platforms. No transfer until explicit confirmation.
let uploadInFlight=false;
phoneUi.addFiles=files=>{
 if(uploadInFlight)return;
 show('looks');
 page('looks').querySelector('.upload-editor')?.addFiles(files);
};
function prepareUpload(){
  if(uploadInFlight || page('looks').querySelector('.upload-editor'))return;
  const body=el('div','upload-editor');
  const picker=el('input');picker.type='file';picker.hidden=true;picker.multiple=true;
  picker.accept='image/*,video/*';
  const choose=el('button','stage-pick');
  choose.append(icon('upload'),el('b','',H('chooseMedia')),el('small','',H('localOnly')));
  choose.onclick=()=>picker.click();
  const list=el('div','stage-list');
  const send=el('button','halo-action send-media',H('uploadShort'));send.disabled=true;
  const chosen=[];
  function sync(){
   send.disabled=!chosen.length;
   send.textContent=H('uploadShort')+(chosen.length?' · '+chosen.length:'');
  }
  body.addFiles=files=>{
   for(const file of files){
    const video=file.type.startsWith('video/')||/\.(mp4|mov|m4v|webm|mkv|avi)$/i.test(file.name);
    const item={file,video};chosen.push(item);
    const row=el('button','stage-file');
    row.append(icon(video?'live':'looks'),el('span','',file.name),el('b','','×'));
    row.onclick=()=>{chosen.splice(chosen.indexOf(item),1);row.remove();sync();};
    list.append(row);
   }
   sync();
  };
  picker.onchange=()=>{body.addFiles(picker.files);picker.value='';};
  send.onclick=async()=>{
   if(!chosen.length||send.disabled)return;
   send.disabled=true;
   const photos=chosen.filter(i=>!i.video).map(i=>i.file);
   const videos=chosen.filter(i=>i.video).map(i=>i.file);
   uploadInFlight=true;
   body.remove();
   setMediaUpload('photo','');setMediaUpload('video','');
   try {
    if(photos.length)await sendPhotos(photos);
    if(videos.length)await sendVideos(videos);
   } finally {
    uploadInFlight=false;
    if(tab==='looks')prepareUpload();
   }
  };
  body.append(picker,choose,list,send);
  page('looks').append(body);
}
function familySummary(k){
 const senior=familyKind==='elders';
 const info=el('div','pocket-usage'+(senior?' senior':''));
 info.append(el('b','',H(senior?'elders':'todayTitle')));
 if(!senior){
  const n=Number(k.usedMin), limit=Number(k.limitMin);
  info.append(el('strong','',Number.isFinite(n)?n+' '+H('min'):'—'));
  if(limit>0){
   const line=el('progress');line.max=limit;line.value=Math.max(0,n||0);
   info.append(line,el('small','',H('limitTitle')+' '+limit+' '+H('min')));
  }
 }else info.append(el('strong','',H(k.active&&k.kind==='elders'?'active':'inactive')));
 return info;
}

show = function(next, keepScroll = false, fromHistory = false) {
 if (next === 'appMenu') next='home';
 if (next === 'personalize') next='dashboard';
 if (next === 'upload') next='looks';
 if (next === 'wallpaper' || (next === 'gallery' && !galleryType)) next='builtins';
 if (next === 'screensaver') next='saver';
 if (next === 'gallery' && galleryType === 'video' && (lite || state?.halo?.onlineVideoEnabled === false)) next=lite?'builtins':'live';
 if (next === 'more') next = 'about'; // Preserve old language bookmarks.
 if (next === 'performance') next = 'remote';
 if (!pageIds.includes(next)) next = 'dashboard';
 const previous = tab;
 if(previous==='looks' && next!==previous)page('looks').querySelector('.upload-editor')?.remove();
 if(next==='looks')prepareUpload();
 if (previous && previous !== next) scrolls[previous] = window.scrollY;
 if (previous === 'parentQuiz' && next !== previous) closeParentQuiz();
 if (previous === 'gallery' && next !== 'gallery') { galleryGeneration++; galleryHost.replaceChildren(); }
 tab = next;
 document.querySelectorAll('section[data-tab]').forEach(section => section.hidden = section.dataset.tab !== next);
 const isHome = next === 'dashboard';
 header.hidden = isHome;
 editApps.hidden = next !== 'home' || arrView !== null;
 if(next==='home' && previous!=='home')expandedApps=true;
 if(previous==='home' && next!=='home'){editingOrder=false;arrView=null;expandedApps=false;expandedHidden=false;}
 main.classList.toggle('halo-home', isHome);
 main.classList.toggle('halo-support-page', next === 'donate');
 const titleKey = {home:'appsTitle', avatar:'profileTitle', looks:'uploadTitle',desktop:'dockLook',saver:'saverSettings', about:'aboutSettings', gallery:'onlineImages',
  diagnostics:'diagnosticsPage', donate:'supportAuthor'}[next] || next;
 title.textContent = H(titleKey);
 legacyBack.hidden = true;
 pocketRoute(next);
 if (!fromHistory) {
  const url = '#' + next;
  if (keepScroll) history.replaceState(history.state?.halo === next ? history.state : {halo:next,integrated}, '', url);
  else if (location.hash !== url) history.pushState({halo:next, integrated, from:previous}, '', url);
 }
 window.scrollTo(0, keepScroll ? (scrolls[next] || 0) : 0);
 stateJson = '';
 render();
 if (isHome) refreshPreview();
 if (next === 'inputPage' && previous !== next && lite) discoverInputs();
 if (next === 'gallery' && next !== previous) loadGallery();
 if (next === 'parentQuiz' && (next !== previous || !parentEditor)) openParentQuiz();
};
window.addEventListener('popstate',()=>{if(!sheet.hidden)closeSheet();show(location.hash.slice(1)||'dashboard',true,true);});
render=function(){if(!state)return;const json=JSON.stringify(state);if(json===stateJson)return;stateJson=json;
 if(tab==='inputPage')renderInputs();if(tab==='home'){renderArrange(false);legacyBack.hidden=true;}if(tab==='static')renderPhotos();if(tab==='builtins')renderBuiltins();if(tab==='live')renderVideoDesktop();if(tab==='live'||tab==='saver')renderScreensaver();if(tab==='clock')renderMore();if(tab==='avatar')renderAvatar();renderSettings();if(tab==='family')renderFamily(false);updatePocket();};
refresh=function(){
 return pollState(() => {
  const active=document.activeElement;
  return document.hidden || arrSaving || arrDragging ||
    !!(active && /^(INPUT|SELECT|TEXTAREA)$/.test(active.tagName));
 }, online => {
  updateConnection(online);
 });
};
show(initial,true);
if(state)updateConnection(true);
else refresh();
document.addEventListener('visibilitychange',()=>{if(!document.hidden && tab==='dashboard')refreshPreview();});
})();
