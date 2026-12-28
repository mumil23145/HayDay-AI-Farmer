# HayDay AI vision backend (Cloudflare Worker)

This Worker is the server-side bridge between the Android app and a vision-capable OpenAI model. The OpenAI API key is stored as a Cloudflare Worker secret and is never included in the Android APK.

## Required secrets

Configure these in the Cloudflare dashboard or with Wrangler:

- `OPENAI_API_KEY`: an OpenAI API key with API billing enabled.
- `APP_ACCESS_TOKEN`: a long random token used by the Android client to call this private endpoint.

Optional variables:

- `OPENAI_MODEL`: defaults to `gpt-6.3-astra`; change it to a vision-capable model available to your API project.
- `ALLOWED_ORIGIN`: optional exact browser origin. Native Android requests normally do not send an Origin header.

## Deploy

1. Create a Cloudflare account and open Workers & Pages.
2. Install Wrangler locally: `npm install -D wrangler`.
3. From this directory, run `npx wrangler secret put OPENAI_API_KEY`.
4. Run `npx wrangler secret put APP_ACCESS_TOKEN` and provide a long random value.
5. Run `npx wrangler deploy`.
6. Check `https://YOUR-WORKER.workers.dev/health`.

The free Workers plan currently includes a daily request allowance, but model API usage is billed separately by the model provider. See the official pricing and limits pages before deployment.

## API

`POST /v1/vision/analyze`

Headers:
- `Authorization: Bearer YOUR_APP_ACCESS_TOKEN`
- `Content-Type: application/json`

JSON body:
```json
{
  "question": "ماذا ترى في هذه الصورة؟",
  "image": "data:image/jpeg;base64,..."
}
```

Success:
```json
{ "answer": "أرى ...", "model": "gpt-6.3-astra" }
```

The Worker validates the image type and payload size, does not log image contents, and sends the image to the OpenAI Responses API with `store: false`. The access token embedded in a distributed APK can be extracted; it is an initial access gate, not strong per-user authentication. Before public distribution, add stronger user authentication and abuse/rate controls.

## Important

- This Worker is source code only until deployed by the account owner.
- No API key or deployed endpoint is included in the repository.
- The Android app is not connected to this endpoint yet; the next implementation step is the Android client, image capture handoff, and UI state/error handling.
