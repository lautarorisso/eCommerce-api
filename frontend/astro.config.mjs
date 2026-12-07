import { defineConfig } from 'astro/config';

// Static build served by the Spring Boot API at "/". In development, `npm run dev`
// proxies the API calls to a backend running on localhost:8080.
export default defineConfig({
  output: 'static',
  server: { port: 4321 },
  vite: {
    server: {
      proxy: {
        '/api': 'http://localhost:8080',
        '/scalar': 'http://localhost:8080',
        '/v3': 'http://localhost:8080',
      },
    },
  },
});
