// FitSync face recognition (browser side). Uses face-api.js (assets/face-api.min.js) with the models in assets/models/.
// The browser only turns a face into 128 numbers. Matching and check-in happen on the server.
(function () {
  var MODELS = 'assets/models', ready = null;

  function load() {
    if (ready) return ready;
    ready = (async function () {
      var tf = faceapi.tf;
      // GPU first; without WebGL fall back to the plain CPU backend (slower, but needs nothing and works under the site's security policy)
      var gpu = false;
      try { gpu = await tf.setBackend('webgl'); } catch (e) { gpu = false; }
      if (!gpu) await tf.setBackend('cpu');
      await tf.ready();
      await Promise.all([
        faceapi.nets.tinyFaceDetector.loadFromUri(MODELS),
        faceapi.nets.faceLandmark68Net.loadFromUri(MODELS),
        faceapi.nets.faceRecognitionNet.loadFromUri(MODELS)
      ]);
    })();
    ready.catch(function () { ready = null; });
    return ready;
  }

  // every face in an <img> or <video>, each with .detection.box, .detection.score and .descriptor (128 numbers)
  function detect(input, inputSize, score) {
    var o = new faceapi.TinyFaceDetectorOptions({ inputSize: inputSize || 320, scoreThreshold: score || 0.5 });
    return faceapi.detectAllFaces(input, o).withFaceLandmarks().withFaceDescriptors();
  }

  function dist(a, b) {
    var s = 0;
    for (var i = 0; i < a.length; i++) { var x = a[i] - b[i]; s += x * x; }
    return Math.sqrt(s);
  }

  function mean(list) {
    var out = new Array(128).fill(0);
    list.forEach(function (d) { for (var i = 0; i < 128; i++) out[i] += d[i] / list.length; });
    return out;
  }

  function post(url, fields) {
    var body = new URLSearchParams();
    Object.keys(fields).forEach(function (k) { body.append(k, fields[k]); });
    return fetch(url, { method: 'POST', body: body, credentials: 'same-origin', headers: { 'Accept': 'application/json' } })
      .then(function (r) { return r.json().catch(function () { return { ok: false, msg: 'Unexpected reply from the server (HTTP ' + r.status + ').' }; }); });
  }

  window.FitFace = { load: load, detect: detect, dist: dist, mean: mean, post: post };
})();
