#!/usr/bin/env node
// Converts the OpenAPI document of the API into a Postman collection (v2.1), with no dependencies.
// Usage: node scripts/generate-postman.mjs <openapi.json> <out.postman_collection.json>
import { readFileSync, writeFileSync, mkdirSync } from 'node:fs';
import { dirname } from 'node:path';

const [, , input, output] = process.argv;
if (!input || !output) {
  console.error('Usage: node scripts/generate-postman.mjs <openapi.json> <out.json>');
  process.exit(1);
}

const spec = JSON.parse(readFileSync(input, 'utf8'));
const METHODS = ['get', 'post', 'put', 'patch', 'delete'];

const deref = (node) => {
  let current = node;
  let guard = 0;
  while (current && current.$ref && guard++ < 20) {
    const parts = current.$ref.replace(/^#\//, '').split('/');
    current = parts.reduce((acc, key) => (acc ? acc[key] : undefined), spec);
  }
  return current;
};

// Builds an example value from a schema: explicit examples win, then enum/default, then a typed placeholder.
const exampleFor = (schemaNode, depth = 0) => {
  const schema = deref(schemaNode);
  if (!schema || depth > 6) return null;
  if (schema.example !== undefined) return schema.example;
  if (schema.enum?.length) return schema.enum[0];
  if (schema.default !== undefined) return schema.default;
  if (schema.allOf) return Object.assign({}, ...schema.allOf.map((s) => exampleFor(s, depth + 1) ?? {}));
  switch (schema.type) {
    case 'object': {
      const out = {};
      for (const [key, value] of Object.entries(schema.properties ?? {})) out[key] = exampleFor(value, depth + 1);
      return out;
    }
    case 'array':
      return [exampleFor(schema.items, depth + 1)];
    case 'integer':
    case 'number':
      return 1;
    case 'boolean':
      return true;
    case 'string':
      return schema.format === 'date-time' ? '2026-12-07T15:00:00' : 'string';
    default:
      return schema.properties ? exampleFor({ ...schema, type: 'object' }, depth) : null;
  }
};

const jsonContent = (content) => {
  if (!content) return undefined;
  const key = Object.keys(content).find((k) => k.includes('json'));
  return key ? { mediaType: key, media: content[key] } : undefined;
};

const mediaExample = (media) => {
  if (!media) return undefined;
  if (media.example !== undefined) return media.example;
  const named = media.examples && Object.values(media.examples)[0];
  if (named?.value !== undefined) return named.value;
  return exampleFor(media.schema);
};

const pretty = (value) => JSON.stringify(value, null, 2);

// Sample values for the collection variables used in paths and query strings.
const VARIABLES = { baseUrl: 'http://localhost:8090', token: '', userId: '', cartId: '', productId: '1', orderId: '', categoryId: '1' };
const variableFor = (name) => {
  const lowered = name.toLowerCase();
  if (lowered.includes('product')) return 'productId';
  if (lowered.includes('order')) return 'orderId';
  if (lowered.includes('cart')) return 'cartId';
  if (lowered.includes('user')) return 'userId';
  if (lowered === 'id') return 'categoryId';
  return null;
};

const publicOperation = (path, method) =>
  path.startsWith('/api/auth/') || path.startsWith('/health') || path.startsWith('/api/payments/webhook') ||
  (method === 'get' && (path.startsWith('/api/products') || path.startsWith('/api/categories')));

const buildItem = (path, method, operation) => {
  const parameters = (operation.parameters ?? []).map(deref);
  const pathParams = parameters.filter((p) => p.in === 'path');
  const queryParams = parameters.filter((p) => p.in === 'query');

  const pathSegments = path.replace(/^\//, '').split('/').map((segment) => {
    const match = segment.match(/^\{(.+)\}$/);
    return match ? `:${match[1]}` : segment;
  });
  const query = queryParams.map((p) => {
    const sample = p.example ?? exampleFor(p.schema);
    return { key: p.name, value: String(p.name === 'cartId' ? '{{cartId}}' : p.name === 'productId' ? '{{productId}}' : sample ?? ''), disabled: !p.required };
  });
  const variable = pathParams.map((p) => ({ key: p.name, value: `{{${variableFor(p.name) ?? p.name}}}`, description: p.description }));

  const request = {
    method: method.toUpperCase(),
    header: [],
    url: {
      raw: `{{baseUrl}}/${pathSegments.join('/')}${query.filter((q) => !q.disabled).length ? '?' + query.filter((q) => !q.disabled).map((q) => `${q.key}=${q.value}`).join('&') : ''}`,
      host: ['{{baseUrl}}'],
      path: pathSegments,
      query,
      variable,
    },
    description: [operation.summary, operation.description].filter(Boolean).join('\n\n'),
  };

  const body = jsonContent(deref(operation.requestBody)?.content);
  if (body) {
    request.header.push({ key: 'Content-Type', value: 'application/json' });
    request.body = { mode: 'raw', raw: pretty(mediaExample(body.media)), options: { raw: { language: 'json' } } };
  }
  if (publicOperation(path, method)) request.auth = { type: 'noauth' };

  const responses = Object.entries(operation.responses ?? {}).map(([code, response]) => {
    const resolved = deref(response);
    const content = jsonContent(resolved.content);
    return {
      name: `${code} ${resolved.description ?? ''}`.trim(),
      originalRequest: { method: request.method, header: request.header, url: request.url, body: request.body },
      status: resolved.description ?? code,
      code: Number(code) || 200,
      _postman_previewlanguage: 'json',
      header: content ? [{ key: 'Content-Type', value: content.mediaType }] : [],
      body: content ? pretty(mediaExample(content.media)) : '',
    };
  });

  return { name: operation.summary ?? `${method.toUpperCase()} ${path}`, request, response: responses };
};

// "Start here" folder: demo logins that store the token and the user's cart id.
const saveSession = [
  'const data = pm.response.json();',
  "pm.collectionVariables.set('token', data.token);",
  "pm.collectionVariables.set('userId', data.userId);",
  "pm.sendRequest({ url: pm.variables.replaceIn('{{baseUrl}}/api/carts/user/') + data.userId,",
  "  method: 'GET', header: { Authorization: 'Bearer ' + data.token } }, (err, res) => {",
  "  if (!err && res.code === 200) { pm.collectionVariables.set('cartId', res.json().id); }",
  '});',
];
const demoLogin = (role, label) => ({
  name: `Demo login as ${label}`,
  event: [{ listen: 'test', script: { type: 'text/javascript', exec: saveSession } }],
  request: {
    method: 'POST',
    auth: { type: 'noauth' },
    header: [{ key: 'Content-Type', value: 'application/json' }],
    body: { mode: 'raw', raw: pretty({ role }), options: { raw: { language: 'json' } } },
    url: { raw: '{{baseUrl}}/api/auth/demo-login', host: ['{{baseUrl}}'], path: ['api', 'auth', 'demo-login'] },
    description: 'Returns a JWT with no credentials and stores it in the {{token}} variable (also {{userId}} and {{cartId}}).',
  },
  response: [],
});

const folders = new Map();
for (const [path, item] of Object.entries(spec.paths ?? {})) {
  for (const method of METHODS) {
    const operation = item[method];
    if (!operation) continue;
    const tag = operation.tags?.[0] ?? 'Other';
    if (!folders.has(tag)) folders.set(tag, []);
    folders.get(tag).push(buildItem(path, method, operation));
  }
}

const collection = {
  info: {
    name: spec.info?.title ?? 'API',
    description: `${spec.info?.description ?? ''}\n\nRun "Demo login as customer" (or admin) first: it stores the token used by every other request.\nSet {{baseUrl}} to your server. Generated from the OpenAPI document; do not edit by hand.`.trim(),
    schema: 'https://schema.getpostman.com/json/collection/v2.1.0/collection.json',
  },
  auth: { type: 'bearer', bearer: [{ key: 'token', value: '{{token}}', type: 'string' }] },
  variable: Object.entries(VARIABLES).map(([key, value]) => ({ key, value })),
  item: [
    { name: 'Start here', item: [demoLogin('CUSTOMER', 'customer'), demoLogin('ADMIN', 'admin')] },
    ...[...folders.entries()].map(([name, items]) => ({ name, item: items })),
  ],
};

mkdirSync(dirname(output), { recursive: true });
writeFileSync(output, pretty(collection) + '\n');
const requests = [...folders.values()].reduce((sum, items) => sum + items.length, 0);
console.log(`Wrote ${output}: ${folders.size} folders, ${requests} requests`);
