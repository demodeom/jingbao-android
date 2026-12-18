const paths = {
  box: '<path d="m12 3 8 4.5v9L12 21l-8-4.5v-9L12 3Z"/><path d="m4 7.5 8 5 8-5M12 12.5V21M8 5.25l8 4.75"/>',
  home: '<path d="m3 10 9-7 9 7v9a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2z"/><path d="M9 21v-7h6v7"/>',
  search: '<circle cx="10.5" cy="10.5" r="6.5"/><path d="m16 16 4 4"/>',
  apps: '<rect x="3" y="3" width="7" height="7" rx="1.5"/><rect x="14" y="3" width="7" height="7" rx="1.5"/><rect x="3" y="14" width="7" height="7" rx="1.5"/><rect x="14" y="14" width="7" height="7" rx="1.5"/>',
  settings: '<path d="M4 7h16M4 17h16"/><circle cx="9" cy="7" r="2.5" fill="var(--paper)"/><circle cx="15" cy="17" r="2.5" fill="var(--paper)"/>',
  download: '<path d="M12 3v12m-5-5 5 5 5-5M4 16v4h16v-4"/>',
  shield: '<path d="M12 22s7-4 7-10V5l-7-3-7 3v7c0 6 7 10 7 10Z"/><path d="m9 12 2 2 4-4"/>',
  back: '<path d="M20 12H4m6-6-6 6 6 6"/>',
  next: '<path d="m9 6 6 6-6 6"/>',
  close: '<path d="m6 6 12 12M18 6 6 18"/>',
  trash: '<path d="M3 6h18M9 6V3h6v3M5 6l1 15h12l1-15M10 10v7m4-7v7"/>',
  update: '<path d="M20 11a8 8 0 1 0-2 6M20 4v7h-7"/>',
  folder: '<path d="M3 7a2 2 0 0 1 2-2h5l2 2h7a2 2 0 0 1 2 2v10H3z"/>',
  clock: '<circle cx="12" cy="12" r="9"/><path d="M12 7v5l3 2"/>',
  check: '<path d="m5 12 4 4L19 6"/>',
};
const icon = (name) => `<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true">${paths[name]}</svg>`;
const apps = [
  ['yuanbao', '元宝-腾讯旗下AI助手', 'com.tencent.hunyuan.app.chat', '2.97.0', '140.5 MB', '3.97', '深圳市腾讯计算机系统有限公司', 'AI', '支持搜索、文件阅读与智能问答的 AI 助手。'],
  ['hongguo', '红果免费短剧', 'com.phoenix.read', '7.4.9.32', '154.2 MB', '4.66', '北京笔墨留香科技有限公司', '视频', '发现各类短剧，支持按题材浏览。'],
  ['deepseek', 'DeepSeek', 'com.deepseek.chat', '2.10.4', '21.5 MB', '3.93', '杭州深度求索人工智能基础技术研究有限公司', 'AI', '对话式 AI 助手，支持智能问答与文字创作。'],
  ['douyin', '抖音', 'com.ss.android.ugc.aweme', '41.6.0', '340.1 MB', '4.56', '北京抖音科技有限公司', '视频', '浏览、创作与分享短视频。'],
  ['qishui', '汽水音乐', 'com.luna.music', '22.1.0', '120.1 MB', '4.47', '北京抖音科技有限公司', '音乐', '发现新音乐，浏览歌单与推荐。'],
  ['fanqie', '番茄免费小说', 'com.dragon.read', '7.4.9.32', '149.8 MB', '4.82', '北京笔墨留香科技有限公司', '阅读', '浏览网络小说与有声读物。'],
  ['kuaishou', '快手', 'com.smile.gifmaker', '14.11.30.51813', '181.2 MB', '4.74', '北京快手科技有限公司', '视频', '用短视频记录生活。'],
  ['nebula', '快手极速版', 'com.kuaishou.nebula', '14.11.30.12190', '109.0 MB', '4.74', '北京快手科技有限公司', '视频', '浏览短视频内容，发现感兴趣的创作者。', 12190],
  ['wechat', '微信', 'com.tencent.mm', '8.0.81', '283.0 MB', '4.30', '深圳市腾讯计算机系统有限公司', '社交', '微信，是一个生活方式。支持聊天、音视频通话、朋友圈与小程序。', 3240],
].map(([id, name, packageName, versionName, size, score, developer, category, description, versionCode]) => ({id, name, packageName, versionName, size, score, developer, category, description, versionCode}));

const tabs = {home: ['首页', 'home'], search: ['搜索', 'search'], manage: ['管理', 'apps'], settings: ['设置', 'settings']};
const policies = {afterInstall: '安装成功后自动删除', days7: '保留 7 天', days15: '保留 15 天', days30: '保留 30 天', never: '永不删除'};
const defaultFolder = 'Download/净包';
const state = {
  tab: 'home', view: 'home', detail: null, from: 'home', keyword: '', filter: 'all',
  installed: new Map([['wechat', {versionName: '8.0.81', versionCode: 3240}], ['nebula', {versionName: '14.11.20.12170', versionCode: 12170}], ['deepseek', {versionName: '2.10.4'}]]),
  jobs: new Map(), pendingInstall: [], permissions: {folder: false, install: false},
  policy: readPolicy(),
};
const screen = document.querySelector('#screen');
const header = document.querySelector('#header');
const navigation = document.querySelector('#navigation');
const dialog = document.querySelector('#dialog');
const toast = document.querySelector('#toast');
let toastTimer;

function readPolicy() {
  try { const value = localStorage.getItem('jingbao-policy'); return Object.hasOwn(policies, value) ? value : 'days30'; }
  catch { return 'days30'; }
}

function notify(text) {
  clearTimeout(toastTimer);
  toast.textContent = text;
  toastTimer = setTimeout(() => { toast.textContent = ''; }, 2800);
}

const findApp = (id) => apps.find((app) => app.id === id);
const hasUpdate = (app, installed) => Number.isInteger(app.versionCode) && Number.isInteger(installed?.versionCode) && app.versionCode > installed.versionCode;
const assetIcon = (app) => `<img class="app-icon" src="assets/${app.id}.png" alt="" width="45" height="45">`;
const control = (label, action, glyph, data = '', style = '') => `<button type="button" class="button ${style}" data-action="${action}" ${data}>${glyph ? icon(glyph) : ''}${label}</button>`;
const iconControl = (label, action, glyph, data = '', dot = false) => `<button type="button" class="icon-button" aria-label="${label}" title="${label}" data-action="${action}" ${data}>${icon(glyph)}${dot ? '<span class="activity-dot"></span>' : ''}</button>`;
const section = (title, eyebrow, tag = '') => `<div class="section-heading"><div>${eyebrow ? `<p class="eyebrow">${eyebrow}</p>` : ''}<h2>${title}</h2></div>${tag ? `<span class="pill">${tag}</span>` : ''}</div>`;
const empty = (title, text, glyph) => `<div class="empty">${icon(glyph)}<h2>${title}</h2><p>${text}</p></div>`;

function downloadButton(app, label = '下载', style = '') {
  const job = state.jobs.get(app.id);
  if (job?.status === 'downloading') return '<button class="button" disabled>下载中</button>';
  if (job?.status === 'ready') return control('继续安装', 'install', 'download', `data-id="${app.id}"`, style);
  return control(label, 'download', 'download', `data-id="${app.id}"`, style);
}

function appList(items, ranked = false) {
  return `<div class="list">${items.map((app, index) => `<article class="row">
    <button type="button" class="app-link" data-action="detail" data-id="${app.id}">
      ${ranked ? `<span class="rank">${String(index + 1).padStart(2, '0')}</span>` : ''}${assetIcon(app)}
      <span class="row-copy"><span class="row-title">${app.name}</span><span class="meta">${app.category} · ${app.size} · ★ ${app.score}</span></span>
    </button>${downloadButton(app)}
  </article>`).join('')}</div>`;
}

function renderHeader() {
  const active = [...state.jobs.values()].some((job) => job.status === 'downloading' || job.status === 'ready');
  const title = {search: '搜索', manage: '应用管理', settings: '设置', detail: '应用详情', downloads: '下载管理'}[state.view];
  const back = ['detail', 'downloads'].includes(state.view);
  header.innerHTML = `${title ? `<div class="header-title">${back ? iconControl('返回', 'back', 'back') : ''}<h1>${title}</h1></div>` :
    `<div class="brand"><span class="brand-mark">${icon('box')}</span><div><div class="brand-name">净包</div><p class="brand-sub">Android APK 管理</p></div></div>`}
    ${state.view === 'downloads' ? '' : iconControl('下载管理', 'downloads', 'download', '', active)}`;
  navigation.querySelectorAll('button').forEach((button) => {
    if (button.dataset.tab === state.tab) button.setAttribute('aria-current', 'page');
    else button.removeAttribute('aria-current');
  });
}

function renderHome() {
  return `<button class="search-bar" data-action="open-search">${icon('search')}<span>搜索应用名称或包名</span><span class="search-shortcut">搜索</span></button>
    <section class="hero"><div class="hero-copy"><span class="eyebrow">APP DISCOVERY</span><h2>热门应用，一站下载</h2><p>按应用宝流行榜顺序浏览软件</p></div>
      <div class="hero-art">${icon('box')}</div><span class="hero-tag">${icon('shield')} 应用宝 · APK 数据来源</span></section>
    ${section('流行榜', 'TRENDING', '榜单样本')}${appList(apps.slice(0, 7), true)}`;
}

function renderSearch() {
  return `<form id="search-form" role="search"><div class="search-bar">${icon('search')}<input id="keyword" type="search" aria-label="应用名称或包名" placeholder="搜索应用名称或包名" enterkeyhint="search" autocomplete="off"><button class="icon-button" type="button" data-action="clear-search" aria-label="清除搜索">${icon('close')}</button></div></form>
    <div class="chips" aria-label="试试搜索">${['微信', 'DeepSeek', '快手'].map((word) => `<button data-action="keyword" data-word="${word}">${word}</button>`).join('')}</div>
    <div id="search-results"></div>`;
}

function updateSearch() {
  const results = document.querySelector('#search-results');
  if (!results) return;
  const query = state.keyword.trim().toLocaleLowerCase();
  const matches = query ? apps.filter((app) => `${app.name} ${app.packageName}`.toLocaleLowerCase().includes(query)) : [];
  results.innerHTML = matches.length ? section('搜索结果', '', `${matches.length} 项`) + appList(matches) :
    query ? empty('未找到应用', '试试其他关键词或包名。', 'search') : empty('搜索应用宝应用', '输入应用名称或 Android 包名。', 'search');
}

function renderDetail() {
  const app = state.detail;
  return `<section class="detail-card"><div class="detail-top">${assetIcon(app)}<div><h2>${app.name}</h2><p class="meta">${app.developer}</p></div></div>
    <div class="detail-stats"><div><strong>★ ${app.score}</strong><small>评分</small></div><div><strong>${app.size}</strong><small>安装包</small></div><div><strong>${app.versionName}</strong><small>版本</small></div></div>
    ${downloadButton(app, '下载 APK', 'primary')}</section>
    ${app.id === 'wechat' ? `<section class="detail-card"><h3>应用预览</h3><div class="previews">${[1, 2, 3].map((n) => `<button data-action="preview" data-index="${n}" aria-label="查看第 ${n} 张应用截图"><img src="assets/wechat-preview-${n}.png" alt="微信应用截图 ${n}"></button>`).join('')}</div></section>` : ''}
    <section class="detail-card"><h3>应用简介</h3><p>${app.description}</p></section>
    <section class="detail-card"><h3>应用信息</h3><p>分类：${app.category}<br>包名：${app.packageName}<br>APK 来源：应用宝数据接口</p></section>`;
}

function renderManage() {
  const installed = apps.filter((app) => state.installed.has(app.id));
  const updates = installed.filter((app) => hasUpdate(app, state.installed.get(app.id)));
  const visible = state.filter === 'updates' ? updates : installed;
  return `<section class="summary"><div><strong>${updates.length} 个可升级</strong><p class="meta">已安装 ${installed.length} 个应用</p></div>${control('检查', 'check-updates', 'update', '', 'outline')}</section>
    <div class="chips">${[['all', '全部'], ['updates', '可升级']].map(([key, label]) => `<button data-action="filter" data-filter="${key}" aria-pressed="${state.filter === key}">${label}</button>`).join('')}</div>
    ${visible.length ? `<div class="list">${visible.map((app) => {
      const local = state.installed.get(app.id);
      const update = hasUpdate(app, local);
      const version = update ? `${local.versionName} → ${app.versionName}` : `${local.versionName} · ${local.versionCode && app.versionCode ? '无更新' : '版本待确认'}`;
      return `<article class="row"><button type="button" class="app-link" data-action="detail" data-id="${app.id}">${assetIcon(app)}<span class="row-copy"><span class="row-title">${app.name}</span><span class="meta">${version}</span></span></button>
        <div class="row-actions">${update ? downloadButton(app, '升级') : ''}${iconControl(`卸载 ${app.name}`, 'uninstall', 'trash', `data-id="${app.id}"`)}</div></article>`;
    }).join('')}</div>` : empty('暂无应用', '这里会显示符合筛选条件的本机应用。', 'apps')}`;
}

const setting = (title, text, glyph, action) => `<button type="button" class="setting-row" data-action="${action}">${icon(glyph)}<span><strong>${title}</strong><small>${text}</small></span>${icon('next')}</button>`;

function renderSettings() {
  return `${section('下载与安装', '')}<div class="setting-list">
    ${setting('APK 保留时间', policies[state.policy], 'clock', 'retention')}
    ${setting('公共下载目录', `${defaultFolder}/<应用名称>/`.replaceAll('<', '&lt;').replaceAll('>', '&gt;'), 'folder', 'folder')}
    ${setting('安装应用授权', state.permissions.install ? '已授权（演示）' : '未授权（演示）', 'shield', 'permission')}
    </div>${section('关于净包', '')}<div class="setting-list">${setting('免责协议与数据来源', '仅供学习 · APK 来自应用宝', 'shield', 'agreement')}</div>
    <div style="margin-top:12px" class="panel"><p class="meta">净包是 Android APK 管理学习项目。无广告、不收集用户隐私信息、不发送遥测。此页面使用本地样本演示交互。</p></div>`;
}

function renderDownloads() {
  const jobs = [...state.jobs.values()].reverse();
  return `${section('APK 下载', '', `${jobs.length} 项`)}${jobs.length ? jobs.map((job) => {
    const app = findApp(job.id);
    const status = {downloading: `下载中 · ${job.progress}%`, ready: '已下载 · 等待安装', installed: '已安装', cancelled: '下载已取消'}[job.status];
    const action = job.status === 'downloading' ? iconControl('取消下载', 'cancel-download', 'close', `data-id="${app.id}"`) :
      job.status === 'ready' ? downloadButton(app) : job.status === 'installed' && job.retained ? iconControl('删除 APK', 'remove-apk', 'trash', `data-id="${app.id}"`) : '';
    return `<article class="download-card"><div class="row">${assetIcon(app)}<div class="row-copy" style="flex:1"><strong class="row-title">${app.name}</strong><span class="meta">${status}</span></div>${action}</div>
      ${job.status === 'downloading' ? `<progress aria-label="${app.name} 下载进度" max="100" value="${job.progress}"></progress>` : ''}
      ${job.retained ? `<p class="note">${defaultFolder}/${app.name}/ · ${policies[state.policy]}</p>` : ''}</article>`;
  }).join('') : empty('还没有下载记录', '从首页或搜索结果下载 APK 后，可在这里查看进度。', 'download')}`;
}

const views = {home: renderHome, search: renderSearch, detail: renderDetail, manage: renderManage, settings: renderSettings, downloads: renderDownloads};

function render(reset = false) {
  const scroll = screen.scrollTop;
  renderHeader();
  screen.innerHTML = `<div class="page">${views[state.view]()}</div>`;
  if (state.view === 'search') {
    document.querySelector('#keyword').value = state.keyword;
    updateSearch();
  }
  screen.scrollTop = reset ? 0 : scroll;
}

function go(view) {
  state.view = view;
  if (Object.hasOwn(tabs, view)) state.tab = view;
  render(true);
  screen.focus({preventScroll: true});
}

function showDialog(title, glyph, body, actions) {
  dialog.innerHTML = `<div class="dialog-icon">${icon(glyph)}</div><h2 id="dialog-title">${title}</h2>${body}<div class="dialog-actions">${actions}</div>`;
  if (!dialog.open) dialog.showModal();
}

function agreement(startup = false) {
  showDialog('学习项目免责协议', 'shield', '<p>净包仅供学习使用，与腾讯应用宝没有官方隶属关系。</p><p>应用列表、搜索结果、应用详情和 APK 下载地址来自应用宝数据接口；APK 通过应用宝提供的下载地址获取。应用内容及权利归其各自权利人所有。</p><p>当前为交互原型，下载、安装、卸载和权限授予均为模拟。无广告，不收集用户隐私信息，不发送遥测。</p>',
    startup ? control('我已阅读，继续', 'startup', 'check', '', 'primary') : control('关闭', 'dismiss', '', '', 'primary'));
}

function folderPermission({startup = false, app = null} = {}) {
  const context = startup ? 'data-startup="yes"' : app ? `data-id="${app.id}"` : '';
  showDialog('授权下载目录', 'folder', `<p>请选择 Android 公共下载目录。下载的 APK 将按应用名称保存到 <strong>${defaultFolder}/</strong> 下的各个子目录。</p><p>此处演示目录授权，不会读取设备文件。</p>`,
    control('暂不授权', 'dismiss', '', context) + control('模拟授权', 'grant-folder', 'check', context, 'primary'));
}

function installPermission() {
  showDialog('允许安装应用', 'shield', '<p>Android 需要为净包开启「允许安装未知应用」。授权后，下载完成会自动打开安装确认。</p>', control('暂不授权', 'dismiss') + control('模拟授权', 'grant-install', 'check', '', 'primary'));
}

function showNextInstall() {
  if (dialog.open) return;
  while (state.pendingInstall.length) {
    const id = state.pendingInstall.shift();
    if (state.jobs.get(id)?.status !== 'ready') continue;
    const app = findApp(id);
    if (!state.permissions.install) {
      state.pendingInstall.unshift(id);
      installPermission();
      return;
    }
    showDialog('Android 安装确认', 'download', `<p>要${state.installed.has(id) ? '更新' : '安装'}此应用吗？</p><p><strong>${app.name}</strong> · ${app.versionName}<br>APK 来源：应用宝 · 此操作为模拟</p>`,
      control('取消', 'dismiss') + control('确认安装', 'confirm-install', 'check', `data-id="${id}"`, 'primary'));
    return;
  }
}

function queueInstall(id) {
  if (!state.pendingInstall.includes(id)) state.pendingInstall.push(id);
  showNextInstall();
}

function startDownload(app) {
  if (!state.permissions.folder) { folderPermission({app}); return; }
  if (state.jobs.get(app.id)?.status === 'downloading') return;
  const job = {id: app.id, status: 'downloading', progress: 0, retained: false};
  state.jobs.set(app.id, job);
  render();
  notify(`正在下载 ${app.name}（演示）`);
  job.timer = setInterval(() => {
    job.progress = Math.min(100, job.progress + 20);
    if (job.progress === 100) {
      clearInterval(job.timer);
      job.status = 'ready';
      job.retained = true;
      refreshDownloadState();
      queueInstall(app.id);
    } else if (state.view === 'downloads') render();
  }, 360);
}

function refreshDownloadState() {
  if (state.view === 'search') { renderHeader(); updateSearch(); }
  else render();
}

navigation.innerHTML = Object.entries(tabs).map(([tab, [label, glyph]]) => `<button class="nav-button" data-action="tab" data-tab="${tab}"><span>${icon(glyph)}</span><span>${label}</span></button>`).join('');
document.addEventListener('input', (event) => {
  if (event.target.id === 'keyword') { state.keyword = event.target.value; updateSearch(); }
});
document.addEventListener('submit', (event) => {
  if (event.target.id !== 'search-form') return;
  event.preventDefault();
  document.querySelector('#keyword').blur();
});
dialog.addEventListener('cancel', (event) => event.preventDefault());

document.addEventListener('click', (event) => {
  const button = event.target.closest('button[data-action]');
  if (!button || button.disabled) return;
  const {action, id, tab, word, filter, index} = button.dataset;
  const app = findApp(id);
  const job = state.jobs.get(id);
  switch (action) {
    case 'tab': go(tab); break;
    case 'open-search': go('search'); document.querySelector('#keyword').focus(); break;
    case 'keyword': case 'clear-search': {
      state.keyword = word || '';
      const input = document.querySelector('#keyword');
      input.value = state.keyword;
      updateSearch();
      if (!word) input.focus();
      break;
    }
    case 'detail': state.detail = app; state.from = state.view; go('detail'); break;
    case 'downloads': go('downloads'); break;
    case 'back': go(state.view === 'detail' ? state.from : state.tab); break;
    case 'preview': showDialog('应用截图', 'apps', `<img class="preview-large" src="assets/wechat-preview-${index}.png" alt="微信应用截图 ${index}">`, control('关闭', 'dismiss')); break;
    case 'filter': state.filter = filter; render(); break;
    case 'check-updates': notify('检查完成 · 已更新演示结果'); break;
    case 'download': startDownload(app); break;
    case 'install': queueInstall(id); break;
    case 'cancel-download': clearInterval(job.timer); job.status = 'cancelled'; render(); break;
    case 'remove-apk': job.retained = false; render(); notify('已删除本地 APK（演示）'); break;
    case 'confirm-install':
      state.installed.set(id, {versionName: app.versionName, versionCode: app.versionCode});
      job.status = 'installed';
      job.retained = state.policy !== 'afterInstall';
      dialog.close(); refreshDownloadState(); notify(job.retained ? '安装成功（演示）' : '安装成功，APK 已自动删除（演示）'); showNextInstall();
      break;
    case 'uninstall': showDialog('卸载应用', 'trash', `<p>从本机移除「${app.name}」？已下载的 APK 仍按保留设置处理。</p>`, control('取消', 'dismiss') + control('模拟卸载', 'confirm-uninstall', 'trash', `data-id="${id}"`, 'danger')); break;
    case 'confirm-uninstall': state.installed.delete(id); dialog.close(); render(); notify(`已卸载 ${app.name}（演示）`); showNextInstall(); break;
    case 'agreement': agreement(); break;
    case 'folder': folderPermission(); break;
    case 'permission': installPermission(); break;
    case 'startup': folderPermission({startup: true}); break;
    case 'grant-folder':
      state.permissions.folder = true;
      if (button.dataset.startup) { installPermission(); break; }
      dialog.close();
      if (app) startDownload(app);
      else { render(); notify('下载目录已授权（演示）'); }
      showNextInstall();
      break;
    case 'grant-install': state.permissions.install = true; dialog.close(); if (state.view === 'settings') render(); showNextInstall(); break;
    case 'retention':
      showDialog('APK 保留时间', 'clock', `<p>按天保留从下载完成时开始计时。</p><fieldset class="options" aria-label="保留时间">${Object.entries(policies).map(([key, label]) => `<label><input type="radio" name="retention" value="${key}" ${state.policy === key ? 'checked' : ''}>${label}</label>`).join('')}</fieldset>`, control('取消', 'dismiss') + control('保存', 'save-policy', 'check', '', 'primary'));
      break;
    case 'save-policy':
      state.policy = dialog.querySelector('input:checked').value;
      try { localStorage.setItem('jingbao-policy', state.policy); } catch { /* Session-only when browser storage is unavailable. */ }
      dialog.close(); render(); showNextInstall();
      break;
    case 'dismiss':
      if (button.dataset.startup) { installPermission(); break; }
      if (!state.permissions.install && dialog.querySelector('[data-action="grant-install"]')) state.pendingInstall.length = 0;
      dialog.close(); showNextInstall();
      break;
  }
});

render();
agreement(true);
