// Real-time admin: Firestore onSnapshot listeners tell the page to re-fetch itself,
// then only the regions marked data-live="..." are swapped (forms and scan inputs are never touched).
import { initializeApp } from 'https://www.gstatic.com/firebasejs/10.14.1/firebase-app.js';
import { getAuth, signInWithCustomToken } from 'https://www.gstatic.com/firebasejs/10.14.1/firebase-auth.js';
import { getFirestore, collection, query, where, orderBy, limit, onSnapshot }
  from 'https://www.gstatic.com/firebasejs/10.14.1/firebase-firestore.js';

const cfgEl = document.getElementById('fs-live');
if (cfgEl && document.querySelector('[data-live]')) {
  const cfg = cfgEl.dataset;                                   // key, project, today
  const app = initializeApp({ apiKey: cfg.key, projectId: cfg.project });
  const auth = getAuth(app);
  const db = getFirestore(app);

  let busy = false, again = false, timer = null;

  async function refresh() {
    if (busy) { again = true; return; }
    busy = true;
    try {
      const res = await fetch(location.href, { credentials: 'same-origin' });
      if (!res.ok || res.redirected) return;                   // session ended: leave the page alone
      const doc = new DOMParser().parseFromString(await res.text(), 'text/html');
      document.querySelectorAll('[data-live]').forEach(function (el) {
        const fresh = doc.querySelector('[data-live="' + el.dataset.live + '"]');
        if (fresh) el.innerHTML = fresh.innerHTML;
      });
    } catch (err) {
      console.warn('live refresh failed:', err);
    } finally {
      busy = false;
      if (again) { again = false; refresh(); }
    }
  }

  // Several changes at once (e.g. a check-in touches users + checkins + visits) become one refresh
  function poke() { clearTimeout(timer); timer = setTimeout(refresh, 300); }

  function watch(q) {
    let first = true;                                          // the first snapshot is only the initial load
    return onSnapshot(q, function () {
      if (first) { first = false; return; }
      poke();
    }, function (err) {
      console.warn('live listener error:', err.code, err.message);
    });
  }

  (async function () {
    try {
      const res = await fetch('live_token.php', { credentials: 'same-origin' });
      const { token } = await res.json();
      await signInWithCustomToken(auth, token);

      watch(query(collection(db, 'visits'), where('date', '>=', cfg.today)));        // app bookings / cancels
      watch(query(collection(db, 'users'), where('inside', '==', true)));            // who is inside
      watch(query(collection(db, 'users'), orderBy('createdAt', 'desc'), limit(20))); // new sign-ups
      watch(query(collection(db, 'checkins'), orderBy('in', 'desc'), limit(20)));    // check-ins / check-outs
      watch(collection(db, 'walkins'));                                              // walk-in sessions
    } catch (err) {
      console.warn('live sync could not start:', err);
    }
  })();
}