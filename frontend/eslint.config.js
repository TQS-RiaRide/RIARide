import js from '@eslint/js';
import { defineConfig, globalIgnores } from 'eslint/config';
import tseslint from 'typescript-eslint';
import reactHooks from 'eslint-plugin-react-hooks';
import prettier from 'eslint-config-prettier';

// QA Manual, section 3.1: typescript-eslint strict rules, react-hooks rules,
// formatting left to Prettier.
export default defineConfig([
  globalIgnores([
    'dist',
    'dist_keycloak',
    'coverage',
    'public/keycloakify-dev-resources',
    // Generated from the OpenAPI document (npm run api:types).
    'src/backend/api.gen.ts',
  ]),
  js.configs.recommended,
  tseslint.configs.strict,
  {
    files: ['**/*.{ts,tsx}'],
    plugins: { 'react-hooks': reactHooks },
    rules: {
      'react-hooks/rules-of-hooks': 'error',
      'react-hooks/exhaustive-deps': 'warn',
    },
  },
  prettier,
]);
