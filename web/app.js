(() => {
  const $ = selector => document.querySelector(selector);
  const e = {
    loginPanel: $('#loginPanel'),
    remotePanel: $('#remotePanel'),
    loginForm: $('#loginForm'),
    pin: $('#pinInput'),
    pinHint: $('#pinHint'),
    loginError: $('#loginError'),
    reveal: $('#revealPin'),
    deviceName: $('#deviceName'),
    dot: $('#liveDot'),
    connection: $('#connectionText'),
    connectionPill: $('#connectionPill'),
    latency: $('#latency'),
    heroLatency: $('#heroLatency'),
    heroHost: $('#heroHost'),
    heroVersion: $('#heroVersion'),
    heroTransport: $('#heroTransport'),
    canvas: $('#screenCanvas'),
    stage: $('#screenStage'),
    placeholder: $('.screen-placeholder'),
    resolution: $('#screenResolution'),
    streamMeta: $('#streamMeta'),
    overlay: $('#screenOverlay'),
    trackpad: $('#trackpad'),
    cursor: $('#trackpadCursor'),
    toast: $('#toast'),
    typeForm: $('#typeForm'),
    typeInput: $('#typeInput'),
    sessionRole: $('#sessionRole'),
    connectionBanner: $('#connectionBanner'),
    connectionBannerText: $('#connectionBannerText'),
    screenPlaceholderText: $('#screenPlaceholderText'),
    serverDot: $('#serverDot'),
    serverStatus: $('#serverStatus'),
    serverMeta: $('#serverMeta'),
    footerVersion: $('#footerVersion'),
    footerServer: $('#footerServer'),
    accessHint: $('#accessHintText'),
    diagnosticsPanel: $('#diagnosticsPanel'),
    diagnosticsContent: $('#diagnosticsContent'),
  };

  let token = '';
  let ws = null;
  let reconnectTimer = null;
  let reconnectCountdown = null;
  let intentionalClose = false;
  let screenWidth = 1920;
  let screenHeight = 1080;
  let mode = 'trackpad';
  let lastPoint = null;
  let pointerDown = false;
  let toastTimer = null;
  let pingAt = 0;
  let reconnectAttempts = 0;
  let padStart = null;
  let pairCodeExpiry = null;
  let pairCodeCountdown = null;
  let serverVersion = '0.4.0';
  let currentRole = '';
  let currentControlMode = '';
  let lastLatency = null;
  const activeModifiers = new Set();
  const ctx = e.canvas.getContext('2d', { alpha: false });

  const port = () => location.port || (location.protocol === 'https:' ? '443' : '80');
  const secure = () => location.protocol === 'https:' || location.hostname === 'localhost' || location.hostname === '127.0.0.1';
  const compactHost = () => `${location.hostname}:${port()}`;

  function toast(message) {
    e.toast.textContent = message;
    e.toast.classList.add('show');
    clearTimeout(toastTimer);
    toastTimer = setTimeout(() => e.toast.classList.remove('show'), 2600);
  }

  function updateBanner(message, visible) {
    if (!e.connectionBanner) return;
    e.connectionBanner.classList.toggle('hidden', !visible);
    if (message) e.connectionBannerText.textContent = message;
  }

  function setConnection(text, state = 'offline') {
    e.connection.textContent = text;
    e.connectionPill.dataset.state = state;
    e.connectionPill.classList.toggle('online', state === 'online');
    e.connectionPill.classList.toggle('connecting', state === 'connecting');
    if (e.sessionRole && state !== 'online') {
      e.sessionRole.textContent = state === 'connecting' ? 'RECONNECTING' : text;
    }
    e.dot.style.background = state === 'online' ? 'var(--mint)' : state === 'connecting' ? 'var(--orange)' : '#f0b56d';
  }

  function updateLatency(value) {
    lastLatency = value;
    const rounded = Math.round(value);
    e.latency.textContent = `${rounded} ms`;
    if (e.heroLatency) e.heroLatency.textContent = `${rounded} ms round trip`;
  }

  function resetLatency() {
    lastLatency = null;
    e.latency.textContent = '— ms';
    if (e.heroLatency) e.heroLatency.textContent = 'Live diagnostics';
  }

  function updatePinHint() {
    const length = e.pin.value.length;
    const caps = typeof e.pin.getModifierState === 'function' && e.pin.getModifierState('CapsLock');
    let text = 'Use the host PIN configured on your device. A 12+ character PIN is recommended. Never share it with anyone.';
    let warning = false;
    if (length > 0 && length < 12) {
      text = `${length} character${length === 1 ? '' : 's'} entered — any valid host PIN works, but 12+ characters is recommended.`;
      warning = true;
    } else if (length >= 12) {
      text = `${length} characters · PIN length looks good.`;
    }
    if (caps) {
      text = 'Caps Lock is on. ' + text;
      warning = true;
    }
    e.pinHint.textContent = text;
    e.pinHint.classList.toggle('warning', warning);
  }

  function describeNetwork(net) {
    const parts = [];
    if (net && typeof net === 'object') {
      const dns = net.dns_nameservers || net.dns_servers || net.dns;
      if (Array.isArray(dns) && dns.length) parts.push(`DNS ${dns.join(', ')}`);
      if (Array.isArray(net.addresses) && net.addresses.length) {
        parts.push(net.addresses.map(a => typeof a === 'string' ? a : (a.address || a.ip || '')).filter(Boolean).join(', '));
      } else if (Array.isArray(net.lan_addresses) && net.lan_addresses.length) {
        parts.push(net.lan_addresses.join(', '));
      }
      const ts = net.tailscale;
      if (ts && ts.installed) parts.push(`Tailscale ${ts.state || 'present'}${ts.self ? ` (${ts.self})` : ''}${typeof ts.peer_count === 'number' ? ` · ${ts.peer_count} peers` : ''}`);
      else if (ts && !ts.installed) parts.push('Tailscale not installed');
      const docker = net.docker;
      if (docker && typeof docker.installed === 'boolean') parts.push(docker.installed ? 'Docker available' : 'Docker not installed');
      const tools = net.network_tools || net.tools;
      if (tools && typeof tools === 'object') {
        const available = Object.entries(tools).filter(([, value]) => value).map(([key]) => key);
        if (available.length) parts.push(`Tools: ${available.join(', ')}`);
      }
    }
    return parts.length ? parts.join(' · ') : 'Network diagnostics are unavailable for this role or host.';
  }

  function diagnosticCard(label, main, detail) {
    const card = document.createElement('div');
    card.className = 'diagnostic-card';
    const eyebrow = document.createElement('span');
    eyebrow.className = 'eyebrow';
    eyebrow.textContent = label;
    const primary = document.createElement('b');
    primary.textContent = main;
    const secondary = document.createElement('small');
    secondary.textContent = detail;
    card.append(eyebrow, primary, secondary);
    return card;
  }

  async function refreshDiagnostics() {
    if (!e.diagnosticsContent) return;
    const cards = [];
    const online = ws && ws.readyState === WebSocket.OPEN;
    cards.push(diagnosticCard(
      'SESSION',
      token ? `Authenticated${currentRole ? ` as ${currentRole}` : ''}` : 'Not signed in',
      online ? `WebSocket open · policy ${currentControlMode || 'unknown'}${lastLatency !== null ? ` · ${Math.round(lastLatency)} ms` : ''}` : `Socket closed · reconnect attempts ${reconnectAttempts}`,
    ));
    cards.push(diagnosticCard(
      'HOST',
      `PocketRemote ${serverVersion}`,
      `Served at ${compactHost()} over ${location.protocol.replace(':', '').toUpperCase()} · ${secure() ? 'trusted context' : 'private network required'}`,
    ));
    if (token) {
      try {
        const net = await api('/api/network');
        cards.push(diagnosticCard('NETWORK', net && net.tailscale && net.tailscale.self ? net.tailscale.self : compactHost(), describeNetwork(net)));
      } catch (error) {
        cards.push(diagnosticCard('NETWORK', 'Diagnostics unavailable', error.message || 'The host did not return network diagnostics.'));
      }
      try {
        const audit = await api('/api/audit?limit=8');
        const events = Array.isArray(audit.events) ? audit.events : [];
        const latest = events[0];
        cards.push(diagnosticCard(
          'RECENT ACTIVITY',
          latest ? `${latest.event || 'event'}${latest.ts ? ` · ${new Date(latest.ts * 1000).toLocaleTimeString()}` : ''}` : 'No recent events',
          latest ? (latest.detail || latest.device_id || `Showing ${events.length} recent host event(s).`) : 'The host audit log is empty.',
        ));
      } catch (error) {
        cards.push(diagnosticCard('RECENT ACTIVITY', 'Audit log unavailable', error.message || 'Administrator access is required.'));
      }
    } else {
      cards.push(diagnosticCard('NETWORK', 'Sign in to inspect host diagnostics', 'Network and audit data require an authenticated session.'));
    }
    e.diagnosticsContent.replaceChildren(...cards);
  }

  async function refreshHealth() {
    try {
      const response = await fetch('/api/health', { cache: 'no-store' });
      if (!response.ok) throw Error(`HTTP ${response.status}`);
      const data = await response.json();
      serverVersion = data.version || serverVersion;
      e.heroVersion.textContent = `v${serverVersion}`;
      e.footerVersion.textContent = serverVersion;
      e.serverStatus.textContent = 'Host online';
      e.serverDot.classList.add('online');
      e.serverMeta.textContent = `PocketRemote ${serverVersion} · ${location.protocol.replace(':', '').toUpperCase()} listening on ${compactHost()}`;
      e.footerServer.textContent = `HOST ONLINE · v${serverVersion}`;
    } catch {
      e.serverStatus.textContent = 'Host unreachable';
      e.serverDot.classList.remove('online');
      e.serverMeta.textContent = `Start PocketRemote on the host and confirm ${compactHost()} is reachable on the right port.`;
      e.footerServer.textContent = 'HOST UNREACHABLE';
    }
  }

  function configureHostHints() {
    e.heroHost.textContent = compactHost();
    const proto = location.protocol === 'https:' ? 'HTTPS' : 'HTTP';
    e.heroTransport.textContent = location.protocol === 'https:' ? 'HTTPS · encrypted' : 'HTTP · private LAN / VPN only';
    const host = location.hostname;
    const local = host === 'localhost' || host === '127.0.0.1' || host === '::1' || host === '[::1]';
    if (local) {
      e.accessHint.textContent = `You are on the host device. On your phone or another computer, open http://<host-LAN-IP>:${port()} or your Tailscale address.`;
    } else if (location.protocol !== 'https:') {
      e.accessHint.textContent = `Connected to ${location.hostname}:${port()} over plain HTTP. Use this only on a trusted LAN, VPN or SSH tunnel; never port-forward it publicly.`;
    } else {
      e.accessHint.textContent = `Connected securely to ${location.hostname}:${port()}. Pair only devices you own.`;
    }
    if (location.protocol !== 'https:') {
      e.heroTransport.title = 'Plain HTTP is acceptable only on a trusted LAN or private VPN.';
    }
    e.heroVersion.textContent = `v${serverVersion}`;
  }

  async function login(pin) {
    let response;
    try {
      response = await fetch('/api/login', {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({ pin, device: e.deviceName.value.trim() || 'Browser device' }),
      });
    } catch {
      throw Error(`Cannot reach ${compactHost()}. Check that PocketRemote is running, the port is correct, and this device is on the same network.`);
    }
    if (!response.ok) {
      if (response.status === 429) throw Error('Too many attempts. Wait a minute and try again.');
      if (response.status === 401 || response.status === 403) throw Error('PIN was not accepted. Check the host PIN and try again.');
      let detail = '';
      try { detail = (await response.text()).slice(0, 140); } catch {}
      throw Error(detail || `Login failed (${response.status}).`);
    }
    return (await response.json()).token;
  }

  async function api(path, method = 'GET', body = null) {
    const options = { method, headers: { 'X-Session-Token': token } };
    if (body !== null) {
      options.headers['Content-Type'] = 'application/json';
      options.body = JSON.stringify(body);
    }
    let response;
    try {
      response = await fetch(path, options);
    } catch {
      throw Error(`Cannot reach ${compactHost()}. Check the connection and try again.`);
    }
    if (!response.ok) {
      let text = '';
      try { text = (await response.text()).slice(0, 180); } catch {}
      if (response.status === 401) {
        if (/administrator|permission/i.test(text)) throw Error(text || 'Host administrator access is required for this action.');
        throw Error('Session expired. Sign in again.');
      }
      if (response.status === 403) throw Error(text || 'This account does not have administrator access.');
      throw Error(text || `Request failed (${response.status})`);
    }
    return response.json();
  }

  async function pairLogin(code) {
    let response;
    try {
      response = await fetch('/api/pair', {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({ code, device: e.deviceName.value.trim() || 'Paired device' }),
      });
    } catch {
      throw Error(`Cannot reach ${compactHost()}. Check the connection, port, and network.`);
    }
    if (!response.ok) {
      let detail = '';
      try { detail = (await response.text()).slice(0, 180); } catch {}
      if (response.status === 429) throw Error('Too many attempts. Wait a minute and try again.');
      if (response.status === 401) throw Error('Pairing code is invalid or expired. Generate a fresh code on the host.');
      throw Error(detail || 'Pairing failed. The code may have expired; generate a new one on the host.');
    }
    return (await response.json()).token;
  }

  function enterRemote() {
    e.loginPanel.classList.add('hidden');
    e.remotePanel.classList.remove('hidden');
    intentionalClose = false;
    reconnectAttempts = 0;
    e.pin.value = '';
    updatePinHint();
    refreshHealth();
    connect();
  }

  e.loginForm.addEventListener('submit', async event => {
    event.preventDefault();
    e.loginError.textContent = '';
    const button = e.loginForm.querySelector('button[type=submit]');
    const label = button.querySelector('span');
    const original = label.textContent;
    if (!e.pin.value) {
      e.loginError.textContent = 'Enter the host PIN to continue.';
      updatePinHint();
      return;
    }
    button.disabled = true;
    label.textContent = 'Authenticating…';
    try {
      token = await login(e.pin.value);
      enterRemote();
    } catch (error) {
      e.loginError.textContent = error.message;
    } finally {
      button.disabled = false;
      label.textContent = original;
    }
  });

  e.pin.addEventListener('input', updatePinHint);
  e.pin.addEventListener('keyup', event => {
    if (event.getModifierState) updatePinHint();
  });
  e.pin.addEventListener('focus', updatePinHint);
  e.pin.addEventListener('blur', updatePinHint);

  e.reveal.addEventListener('click', () => {
    const shown = e.pin.type === 'text';
    e.pin.type = shown ? 'password' : 'text';
    e.reveal.textContent = shown ? 'Show' : 'Hide';
    e.reveal.setAttribute('aria-label', shown ? 'Show PIN' : 'Hide PIN');
  });

  const pairCodeInput = $('#pairCodeInput');
  pairCodeInput.addEventListener('input', () => {
    pairCodeInput.value = pairCodeInput.value.replace(/\D/g, '').slice(0, 6);
  });

  $('#pairForm').addEventListener('submit', async event => {
    event.preventDefault();
    const pairError = $('#pairError');
    pairError.textContent = '';
    const code = pairCodeInput.value.trim();
    if (!/^\d{6}$/.test(code)) {
      pairError.textContent = 'Enter the full 6-digit pairing code from the host.';
      return;
    }
    const button = event.submitter || $('#pairForm button[type=submit]');
    button.disabled = true;
    try {
      token = await pairLogin(code);
      enterRemote();
      pairCodeInput.value = '';
    } catch (error) {
      pairError.textContent = error.message;
    } finally {
      button.disabled = false;
    }
  });

  function clearReconnectTimers() {
    clearTimeout(reconnectTimer);
    clearInterval(reconnectCountdown);
    reconnectTimer = null;
    reconnectCountdown = null;
  }

  function scheduleReconnect() {
    if (intentionalClose || !token) return;
    reconnectAttempts = Math.min(reconnectAttempts + 1, 8);
    const delay = Math.min(15000, 700 * Math.pow(1.7, reconnectAttempts));
    let remaining = Math.ceil(delay / 1000);
    setConnection(`RECONNECTING ${remaining}s`, 'connecting');
    updateBanner(`Connection lost. Retrying ${compactHost()} in ${remaining}s (attempt ${reconnectAttempts} of 8).`, true);
    reconnectCountdown = setInterval(() => {
      remaining -= 1;
      if (remaining > 0) {
        setConnection(`RECONNECTING ${remaining}s`, 'connecting');
        updateBanner(`Connection lost. Retrying ${compactHost()} in ${remaining}s (attempt ${reconnectAttempts} of 8).`, true);
      }
    }, 1000);
    reconnectTimer = setTimeout(() => {
      clearInterval(reconnectCountdown);
      reconnectCountdown = null;
      connect();
    }, delay);
  }

  function connect() {
    clearReconnectTimers();
    if (!token || intentionalClose) return;
    setConnection(reconnectAttempts ? 'RESTORING LINK…' : 'CONNECTING', 'connecting');
    updateBanner(reconnectAttempts ? `Restoring secure link to ${compactHost()}…` : `Opening secure desktop link to ${compactHost()}…`, true);
    const protocol = location.protocol === 'https:' ? 'wss:' : 'ws:';
    ws = new WebSocket(`${protocol}//${location.host}/ws`);
    ws.binaryType = 'blob';
    ws.addEventListener('open', () => ws.send(JSON.stringify({ type: 'auth', token })));
    ws.addEventListener('message', async event => {
      if (event.data instanceof Blob) {
        let bitmap;
        try {
          bitmap = await createImageBitmap(event.data);
        } catch {
          return;
        }
        e.canvas.width = bitmap.width;
        e.canvas.height = bitmap.height;
        ctx.drawImage(bitmap, 0, 0);
        bitmap.close();
        e.canvas.classList.remove('hidden');
        e.placeholder.classList.add('hidden');
        updateBanner('', false);
        return;
      }
      let data;
      try { data = JSON.parse(event.data); } catch { return; }
      if (data.type === 'hello') {
        reconnectAttempts = 0;
        currentRole = data.role || 'viewer';
        currentControlMode = data.control_mode || 'view-only';
        setConnection('CONNECTED', 'online');
        e.sessionRole.textContent = `${currentRole.toUpperCase()} · ${currentControlMode.toUpperCase()}`;
        $('#settingsStatus').textContent = `Connected as ${currentRole}. Host policy: ${currentControlMode}.`;
        updateBanner('', false);
        if (currentRole === 'viewer') toast('Connected in view-only mode; another controller may be active.');
        else toast('Desktop link established.');
        refreshDevices().catch(() => {});
        if (!e.diagnosticsPanel.classList.contains('hidden')) refreshDiagnostics().catch(() => {});
      } else if (data.type === 'screen_meta') {
        screenWidth = data.width || screenWidth;
        screenHeight = data.height || screenHeight;
        e.resolution.textContent = `${screenWidth} × ${screenHeight}`;
      } else if (data.type === 'pong') {
        updateLatency(performance.now() - pingAt);
      } else if (data.type === 'capture_error') {
        toast('Screen capture error: ' + data.message);
      } else if (data.type === 'input_error') {
        toast('Input error: ' + data.message);
      } else if (data.type === 'auth_error') {
        intentionalClose = true;
        token = '';
        currentRole = '';
        clearReconnectTimers();
        e.remotePanel.classList.add('hidden');
        e.loginPanel.classList.remove('hidden');
        updateBanner('', false);
        setConnection('AUTH REQUIRED', 'warning');
        toast('Session expired. Sign in again.');
        try { ws.close(); } catch {}
      }
    });
    ws.addEventListener('close', () => {
      releaseModifiers();
      if (intentionalClose || !token) {
        return;
      }
      setConnection('DISCONNECTED', 'warning');
      toast('Connection interrupted. Trying to reconnect.');
      scheduleReconnect();
    });
    ws.addEventListener('error', () => {
      setConnection('CONNECTION ERROR', 'warning');
    });
  }

  function send(data) {
    if (ws && ws.readyState === WebSocket.OPEN) {
      ws.send(JSON.stringify(data));
      return true;
    }
    return false;
  }

  function sendKey(key, pressed = true) {
    return send({ type: 'key', key, pressed });
  }

  function releaseModifiers() {
    for (const key of activeModifiers) sendKey(key, false);
    activeModifiers.clear();
    document.querySelectorAll('[data-key]').forEach(button => button.classList.remove('active'));
  }

  function normalized(event, element) {
    const rect = element.getBoundingClientRect();
    return {
      x: Math.max(0, Math.min(1, (event.clientX - rect.left) / rect.width)),
      y: Math.max(0, Math.min(1, (event.clientY - rect.top) / rect.height)),
    };
  }

  function pointer(data) {
    send({ type: 'pointer', screen_w: screenWidth, screen_h: screenHeight, ...data });
  }

  // Relative trackpad movement is translated into normalized desktop coordinates.
  e.trackpad.addEventListener('pointerdown', event => {
    if (mode !== 'trackpad') return;
    event.preventDefault();
    e.trackpad.setPointerCapture(event.pointerId);
    pointerDown = true;
    lastPoint = { x: event.clientX, y: event.clientY };
    padStart = { x: event.clientX, y: event.clientY, at: performance.now(), moved: false };
    e.trackpad.classList.add('active');
    e.cursor.style.left = `${event.offsetX}px`;
    e.cursor.style.top = `${event.offsetY}px`;
  });

  e.trackpad.addEventListener('pointermove', event => {
    if (!pointerDown || mode !== 'trackpad' || !lastPoint) return;
    const dx = event.clientX - lastPoint.x;
    const dy = event.clientY - lastPoint.y;
    if (padStart && Math.hypot(event.clientX - padStart.x, event.clientY - padStart.y) > 8) padStart.moved = true;
    lastPoint = { x: event.clientX, y: event.clientY };
    const rect = e.trackpad.getBoundingClientRect();
    const currentX = parseFloat(e.cursor.style.left || rect.width / 2);
    const currentY = parseFloat(e.cursor.style.top || rect.height / 2);
    const speed = Math.min(2.6, Math.max(1, Math.sqrt(Math.abs(dx) + Math.abs(dy)) * 0.32));
    const x = Math.max(0, Math.min(1, (currentX + dx * speed) / rect.width));
    const y = Math.max(0, Math.min(1, (currentY + dy * speed) / rect.height));
    e.cursor.style.left = `${x * rect.width}px`;
    e.cursor.style.top = `${y * rect.height}px`;
    pointer({ kind: 'move', x, y });
  });

  function stopPad() {
    if (pointerDown && padStart && !padStart.moved && performance.now() - padStart.at < 260) click('left');
    pointerDown = false;
    lastPoint = null;
    padStart = null;
    e.trackpad.classList.remove('active');
  }

  e.trackpad.addEventListener('pointerup', stopPad);
  e.trackpad.addEventListener('pointercancel', stopPad);
  e.trackpad.addEventListener('wheel', event => {
    if (mode !== 'trackpad') return;
    event.preventDefault();
    pointer({ kind: 'scroll', dx: Math.sign(event.deltaX), dy: -Math.sign(event.deltaY) });
  }, { passive: false });

  function click(name) {
    pointer({ kind: 'button', button: name, pressed: true });
    setTimeout(() => pointer({ kind: 'button', button: name, pressed: false }), 65);
  }

  e.trackpad.addEventListener('dblclick', () => click('left'));
  document.querySelectorAll('[data-click]').forEach(button => button.addEventListener('click', () => click(button.dataset.click)));
  document.querySelectorAll('[data-shortcut]').forEach(button => button.addEventListener('click', () => send({ type: 'shortcut', name: button.dataset.shortcut })));

  document.addEventListener('visibilitychange', () => {
    if (!document.hidden && token && (!ws || ws.readyState === WebSocket.CLOSED)) {
      reconnectAttempts = 0;
      connect();
    }
  });

  document.querySelectorAll('[data-mode]').forEach(button => button.addEventListener('click', () => {
    mode = button.dataset.mode;
    document.querySelectorAll('[data-mode]').forEach(item => item.classList.toggle('active', item === button));
    e.trackpad.classList.toggle('hidden', mode !== 'trackpad');
    e.canvas.style.cursor = mode === 'direct' ? 'crosshair' : 'default';
    e.overlay.classList.toggle('hidden', mode !== 'direct');
    toast(mode === 'direct' ? 'Tap or drag directly on desktop view.' : 'Trackpad mode enabled.');
  }));

  e.canvas.addEventListener('pointerdown', event => {
    if (mode !== 'direct') return;
    event.preventDefault();
    e.canvas.setPointerCapture(event.pointerId);
    pointer({ kind: 'move', ...normalized(event, e.canvas) });
    pointer({ kind: 'button', button: event.button === 2 ? 'right' : 'left', pressed: true });
  });
  e.canvas.addEventListener('pointermove', event => {
    if (mode === 'direct' && event.buttons) pointer({ kind: 'move', ...normalized(event, e.canvas) });
  });
  function releaseDirect(event) {
    if (mode === 'direct') pointer({ kind: 'button', button: event.button === 2 ? 'right' : 'left', pressed: false });
  }
  e.canvas.addEventListener('pointerup', releaseDirect);
  e.canvas.addEventListener('pointercancel', releaseDirect);
  e.canvas.addEventListener('contextmenu', event => event.preventDefault());

  document.querySelectorAll('[data-key]').forEach(button => button.addEventListener('click', () => {
    const key = button.dataset.key;
    if (['CTRL', 'ALT', 'SHIFT', 'META'].includes(key)) {
      if (activeModifiers.has(key)) {
        activeModifiers.delete(key);
        sendKey(key, false);
        button.classList.remove('active');
      } else {
        activeModifiers.add(key);
        sendKey(key, true);
        button.classList.add('active');
      }
    } else {
      sendKey(key, true);
      setTimeout(() => sendKey(key, false), 60);
    }
  }));

  e.typeForm.addEventListener('submit', event => {
    event.preventDefault();
    if (!e.typeInput.value) return;
    if (!ws || ws.readyState !== WebSocket.OPEN) {
      toast('Connect to the desktop before sending text.');
      return;
    }
    for (const character of e.typeInput.value) {
      sendKey(character, true);
      sendKey(character, false);
    }
    e.typeInput.value = '';
    toast('Text sent to desktop.');
  });

  $('#fullscreenBtn').addEventListener('click', async () => {
    try {
      if (!document.fullscreenElement) await e.stage.requestFullscreen();
      else await document.exitFullscreen();
    } catch {
      toast('Fullscreen is unavailable in this browser.');
    }
  });

  $('#disconnectBtn').addEventListener('click', () => {
    intentionalClose = true;
    clearReconnectTimers();
    releaseModifiers();
    if (ws) {
      try { ws.close(); } catch {}
    }
    token = '';
    currentRole = '';
    currentControlMode = '';
    reconnectAttempts = 0;
    e.remotePanel.classList.add('hidden');
    e.loginPanel.classList.remove('hidden');
    e.pin.value = '';
    updatePinHint();
    resetLatency();
    setConnection('OFFLINE', 'offline');
    updateBanner('', false);
    toast('Session disconnected.');
  });

  $('#qualitySelect').addEventListener('change', () => {
    const fps = Number($('#qualitySelect').value);
    send({ type: 'quality', fps });
    e.streamMeta.textContent = `${fps} FPS target`;
    toast(`Stream target set to ${fps} FPS.`);
  });

  $('#generatePairBtn').addEventListener('click', async () => {
    try {
      const data = await api('/api/pair-code', 'POST', { role: $('#pairRoleSelect').value });
      const result = $('#pairCodeResult');
      const small = result.querySelector('small');
      $('#pairCodeValue').textContent = data.code;
      result.classList.remove('hidden');
      clearInterval(pairCodeCountdown);
      pairCodeExpiry = Date.now() + 120000;
      const update = () => {
        const remaining = Math.max(0, Math.ceil((pairCodeExpiry - Date.now()) / 1000));
        small.textContent = remaining > 0
          ? `Expires in ${remaining}s. Enter it on the pairing screen of the new device.`
          : 'This code expired. Generate a new pairing code.';
        if (remaining <= 0) clearInterval(pairCodeCountdown);
      };
      update();
      pairCodeCountdown = setInterval(update, 1000);
      toast('One-time pairing code generated. Expires in 2 minutes.');
    } catch (error) {
      toast(error.message);
    }
  });

  $('#copyPairCodeBtn').addEventListener('click', async () => {
    const code = $('#pairCodeValue').textContent;
    try {
      await navigator.clipboard.writeText(code);
      toast('Pairing code copied.');
    } catch {
      toast(`Pairing code: ${code}`);
    }
  });

  async function refreshDevices() {
    const data = await api('/api/devices');
    const list = $('#devicesList');
    list.replaceChildren();
    if (!Array.isArray(data.devices) || !data.devices.length) {
      list.textContent = 'No active sessions.';
      return;
    }
    for (const item of data.devices) {
      const row = document.createElement('div');
      row.className = 'device-row';
      const info = document.createElement('div');
      const title = document.createElement('strong');
      title.textContent = item.device;
      const sub = document.createElement('small');
      sub.textContent = `ID ${item.id} · Seen ${item.last_seen ? new Date(item.last_seen * 1000).toLocaleString() : 'unknown'}`;
      info.append(title, sub);
      const actions = document.createElement('div');
      actions.className = 'device-actions';
      const role = document.createElement('span');
      role.className = 'role-tag';
      role.textContent = item.admin ? 'HOST ADMIN' : String(item.role || 'viewer').toUpperCase();
      actions.append(role);
      if (!item.admin) {
        const revoke = document.createElement('button');
        revoke.className = 'utility-btn';
        revoke.textContent = 'Revoke';
        revoke.addEventListener('click', async () => {
          if (!confirm(`Revoke access for ${item.device}?`)) return;
          try {
            await api(`/api/devices/${encodeURIComponent(item.id)}`, 'DELETE');
            toast('Device access revoked.');
            refreshDevices();
          } catch (error) {
            toast(error.message);
          }
        });
        actions.append(revoke);
      }
      row.append(info, actions);
      list.append(row);
    }
  }

  $('#devicesBtn').addEventListener('click', () => {
    const panel = $('#devicesPanel');
    panel.classList.toggle('hidden');
    if (!panel.classList.contains('hidden')) refreshDevices().catch(error => {
      $('#devicesList').textContent = error.message;
      toast(error.message);
    });
  });
  $('#refreshDevicesBtn').addEventListener('click', () => refreshDevices().catch(error => toast(error.message)));

  $('#settingsBtn').addEventListener('click', async () => {
    const panel = $('#settingsPanel');
    panel.classList.toggle('hidden');
    if (!panel.classList.contains('hidden')) {
      try {
        const data = await api('/api/settings');
        $('#controlModeSelect').value = data.control_mode;
        $('#controlModeSelect').dataset.current = data.control_mode;
        $('#settingsFps').value = String(data.fps);
        $('#settingsQuality').value = String(data.jpeg_quality);
        $('#settingsStatus').textContent = `Current host policy: ${data.control_mode}, ${data.fps} FPS, JPEG ${data.jpeg_quality}.`;
      } catch (error) {
        $('#settingsStatus').textContent = error.message;
        toast(error.message);
      }
    }
  });

  $('#saveSettingsBtn').addEventListener('click', async () => {
    const previousMode = $('#controlModeSelect').dataset.current || 'single-controller';
    try {
      const data = await api('/api/settings', 'POST', {
        control_mode: $('#controlModeSelect').value,
        fps: Number($('#settingsFps').value),
        jpeg_quality: Number($('#settingsQuality').value),
      });
      $('#controlModeSelect').dataset.current = data.control_mode;
      $('#settingsStatus').textContent = `Applied: ${data.control_mode}, ${data.fps} FPS, JPEG ${data.jpeg_quality}.`;
      send({ type: 'quality', fps: data.fps });
      e.streamMeta.textContent = `${data.fps} FPS target`;
      toast('Host settings applied.');
      if (previousMode !== data.control_mode && ws && ws.readyState === WebSocket.OPEN) {
        toast('Reconnecting to apply the new control role.');
        ws.close();
      }
    } catch (error) {
      $('#settingsStatus').textContent = error.message;
      toast(error.message);
    }
  });

  $('#debugMode').addEventListener('change', () => {
    const on = $('#debugMode').value === 'on';
    $('#settingsStatus').textContent = on
      ? `Diagnostics: socket ${ws?.readyState === WebSocket.OPEN ? 'open' : 'closed'}, reconnect attempts ${reconnectAttempts}, role ${currentRole || 'none'}, host ${compactHost()}, ${location.protocol.replace(':', '').toUpperCase()}.`
      : 'Developer diagnostics disabled.';
  });

  $('#diagnosticsBtn').addEventListener('click', () => {
    const panel = $('#diagnosticsPanel');
    panel.classList.toggle('hidden');
    if (!panel.classList.contains('hidden')) refreshDiagnostics().catch(error => toast(error.message));
  });
  $('#refreshDiagnosticsBtn').addEventListener('click', () => refreshDiagnostics().catch(error => toast(error.message)));

  configureHostHints();
  updatePinHint();
  refreshHealth();
  setInterval(refreshHealth, 30000);
  setInterval(() => {
    if (ws && ws.readyState === WebSocket.OPEN) {
      pingAt = performance.now();
      send({ type: 'ping', sent_at: pingAt });
    }
  }, 5000);
  window.addEventListener('offline', () => {
    if (token) toast('This device went offline. Waiting for the network to return.');
  });
  window.addEventListener('online', () => {
    if (!token) { refreshHealth(); return; }
    if (!ws || ws.readyState === WebSocket.CLOSED || ws.readyState === WebSocket.CLOSING) {
      reconnectAttempts = 0;
      connect();
    }
  });
})();
