const root = document.documentElement;
const buttons = [...document.querySelectorAll('.switch button')];
const pick = os => {
  root.dataset.os = os;
  buttons.forEach(b => b.setAttribute('aria-pressed', String(b.dataset.os === os)));
};
buttons.forEach(b => b.addEventListener('click', () => {
  const top = b.getBoundingClientRect().top;
  pick(b.dataset.os);
  scrollBy({ top: b.getBoundingClientRect().top - top, behavior: 'instant' });
}));
pick(root.dataset.os);

document.querySelectorAll('pre').forEach(pre => {
  const code = pre.querySelector('code');
  const text = code.textContent;
  code.replaceChildren(...text.split('\n').map(line => Object.assign(document.createElement('span'), { className: 'line', textContent: line })));
  const b = document.createElement('button');
  b.type = 'button';
  b.className = 'copy';
  b.textContent = 'Copy';
  b.addEventListener('click', async () => {
    try {
      await navigator.clipboard.writeText(text);
      b.textContent = 'Copied';
    } catch {
      getSelection().selectAllChildren(code);
      b.textContent = 'Press Ctrl+C';
    }
    setTimeout(() => (b.textContent = 'Copy'), 1600);
  });
  const box = document.createElement('div');
  box.className = 'code';
  pre.replaceWith(box);
  box.append(pre, b);
});

const map = document.getElementById('map');
const note = map.querySelector('.note');
const notes = ['', 'Java is ready.', 'Three folders, one network.', 'All servers are online.', 'You are in the lobby.', 'The first game is open.', 'Your friends are here.', ''];
const steps = [...document.querySelectorAll('.step')];
const after = document.getElementById('plugins');
const show = () => {
  const line = innerHeight * 0.45;
  let at = 0;
  if (after.getBoundingClientRect().top < line) at = 7;
  else for (const s of steps) if (s.getBoundingClientRect().top < line) at = Number(s.dataset.step);
  if (steps[0].getBoundingClientRect().top >= line) at = 7;
  if (map.dataset.at === String(at)) return;
  map.dataset.at = at;
  note.textContent = notes[at];
};
let queued = false;
addEventListener('scroll', () => {
  if (queued) return;
  queued = true;
  requestAnimationFrame(() => { queued = false; show(); });
}, { passive: true });
show();
