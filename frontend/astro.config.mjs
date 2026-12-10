import { defineConfig } from 'astro/config';

// Static build served by the Spring Boot API at "/". In development, `npm run dev`
// proxies the API calls to a backend running on localhost:8090.
export default defineConfig({
  output: 'static',
  server: { port: 4322 }, // 4321 is the wallet's frontend
  vite: {
    server: {
      proxy: {
        '/api': 'http://localhost:8090',
        '/scalar': 'http://localhost:8090',
        '/v3': 'http://localhost:8090',
      },
    },
  },
});
