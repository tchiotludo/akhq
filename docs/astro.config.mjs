import { defineConfig } from 'astro/config';
import starlight from '@astrojs/starlight';

export default defineConfig({
  site: 'https://akhq.io',
  integrations: [
    starlight({
      title: 'AKHQ',
      description:
        'Get all the insight of your Apache Kafka clusters, see topics, browse data inside topics, see consumer groups and their lag, manage your schema registry, see and manage your Kafka Connect cluster status, and more...',
      logo: {
        light: './public/assets/images/logo/akhqio_logo_yellow_white.svg',
        dark: './public/assets/images/logo/akhqio_logo_yellow_dark.svg',
        replacesTitle: true,
      },
      favicon: '/assets/images/logo/favicon.png',
      social: [{ icon: 'github', label: 'GitHub', href: 'https://github.com/tchiotludo/akhq' }],
      editLink: { baseUrl: 'https://github.com/tchiotludo/akhq/edit/dev/docs/' },
      head: [
        {
          tag: 'script',
          attrs: { async: true, src: 'https://www.googletagmanager.com/gtag/js?id=G-F4FCHF9N4G' },
        },
        {
          tag: 'script',
          content:
            "window.dataLayer = window.dataLayer || []; function gtag(){dataLayer.push(arguments);} gtag('js', new Date()); gtag('config', 'G-F4FCHF9N4G');",
        },
      ],
      customCss: ['./src/styles/custom.css'],
      sidebar: [
        { label: 'Quick preview', slug: 'docs' },
        { label: 'Installation', slug: 'docs/installation' },
        {
          label: 'Configurations',
          items: [
            { label: 'Overview', slug: 'docs/configuration' },
            { label: 'Cluster configuration', slug: 'docs/configuration/brokers' },
            {
              label: 'Schema Registry',
              items: [
                { label: 'TIBCO schema registry', slug: 'docs/configuration/schema-registry/tibco' },
                { label: 'Glue schema registry', slug: 'docs/configuration/schema-registry/glue' },
                { label: 'Schema references', slug: 'docs/configuration/schema-registry/schema-references' },
              ],
            },
            {
              label: 'Authentifications',
              items: [
                { label: 'Overview', slug: 'docs/configuration/authentifications' },
                { slug: 'docs/configuration/authentifications/groups' },
                { slug: 'docs/configuration/authentifications/jwt' },
                { slug: 'docs/configuration/authentifications/basic-auth' },
                { slug: 'docs/configuration/authentifications/aws-iam-auth' },
                { slug: 'docs/configuration/authentifications/oidc' },
                { slug: 'docs/configuration/authentifications/github' },
                { slug: 'docs/configuration/authentifications/ldap' },
                { slug: 'docs/configuration/authentifications/header' },
                { slug: 'docs/configuration/authentifications/external' },
              ],
            },
            { slug: 'docs/configuration/docker' },
            { slug: 'docs/configuration/helm' },
            { slug: 'docs/configuration/akhq' },
            { slug: 'docs/configuration/avro' },
            { slug: 'docs/configuration/protobuf' },
            { slug: 'docs/configuration/audit' },
            { slug: 'docs/configuration/others' },
          ],
        },
        { slug: 'docs/topic-data-search' },
        { slug: 'docs/debug' },
        { slug: 'docs/api' },
        { slug: 'docs/dev' },
      ],
    }),
  ],
});
