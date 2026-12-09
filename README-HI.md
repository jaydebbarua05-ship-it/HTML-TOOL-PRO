# HTML TOOL PRO — नई वेबसाइट

यह repository केवल HTML TOOL PRO वेबसाइट और Cloudflare Worker backend के लिए है। Android APK बनाने वाला Android project अभी पुराने `-LT-APK-Builder` repository में है। इसलिए APK workflow को इस repository में न रखें।

## फाइलें
- `web/index.html` — HTML TOOL PRO वेबसाइट
- `cloudflare/src/index.js` — सुरक्षित backend; GitHub API और Actions से बात करता है
- `cloudflare/wrangler.toml` — Cloudflare Worker configuration

## APK build architecture
यह वेबसाइट GitHub API के जरिए पुराने repository `jaydebbarua05-ship-it/-LT-APK-Builder` में HTML, images और icon भेजती है और वहां मौजूद `build-apk.yml` workflow चलाती है। पुराने repository की Android/Gradle फाइलें delete या replace न करें। वहां workflow को compatible updated version से अलग से update करना होगा।

## Cloudflare setup
1. Cloudflare Workers & Pages में Worker deploy करें। `cloudflare` folder से Wrangler चलाएं।
2. GitHub Fine-grained token बनाएं, केवल पुराने `-LT-APK-Builder` repository के लिए। Permissions: Contents Read and write, Actions Read and write, Metadata Read.
3. `wrangler secret put GH_TOKEN` चलाकर token को secret के रूप में सेट करें। इसे वेबसाइट के HTML में कभी न डालें।
4. `cloudflare/wrangler.toml` में `APP_ORIGIN` को वेबसाइट के असली HTTPS origin से बदलें।
5. `web/index.html` में `API_BASE` placeholder को deploy हुए Worker URL से बदलें।
6. Worker deploy करें और वेबसाइट को Cloudflare Pages या किसी static host पर `web` folder से publish करें।

## जरूरी
अभी केवल वेबसाइट और backend की syntax/basic checks हुई हैं। Cloudflare deployment, GitHub API connection और असली Android APK build अभी live test नहीं हुए हैं।
