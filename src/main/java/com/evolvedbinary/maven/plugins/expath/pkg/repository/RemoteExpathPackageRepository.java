/*
 * EXPath Package Repository Maven Plugin
 * Copyright (C) 2024, Evolved Binary Ltd
 *
 * admin@evolvedbinary.com
 * https://www.evolvedbinary.com
 *
 * SPDX-License-Identifier: BUSL-1.1
 *
 * Use of this software is governed by the Business Source License 1.1
 * included in the LICENSE file and at www.mariadb.com/bsl11.
 *
 * Change Date: 2029-07-31
 *
 * On the date above, in accordance with the Business Source License, use
 * of this software will be governed by the Apache License, Version 2.0.
 *
 * Additional Use Grant: Production use of the Licensed Work for a permitted
 * purpose. A Permitted Purpose is any purpose other than a Competing Use.
 * A Competing Use means making the Software available to others in a commercial
 * product or service that: substitutes for the Software; substitutes for any
 * other product or service we offer using the Software that exists as of the
 * date we make the Software available; or offers the same or substantially
 * similar functionality as the Software.
 */
package com.evolvedbinary.maven.plugins.expath.pkg.repository;

import org.apache.http.HttpHost;
import org.apache.http.HttpResponse;
import org.apache.http.auth.AuthScope;
import org.apache.http.auth.UsernamePasswordCredentials;
import org.apache.http.client.CredentialsProvider;
import org.apache.http.client.config.RequestConfig;
import org.apache.http.client.fluent.Executor;
import org.apache.http.client.fluent.Request;
import org.apache.http.conn.ConnectTimeoutException;
import org.apache.http.impl.client.BasicCredentialsProvider;
import org.apache.http.impl.client.CloseableHttpClient;
import org.apache.http.impl.client.HttpClientBuilder;
import org.apache.http.impl.client.HttpClients;
import org.apache.http.impl.conn.PoolingHttpClientConnectionManager;
import org.apache.maven.plugin.MojoExecutionException;
import org.apache.maven.plugin.logging.Log;
import org.apache.maven.settings.Proxy;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.xml.sax.SAXException;

import javax.annotation.Nullable;
import javax.xml.parsers.DocumentBuilder;
import javax.xml.parsers.ParserConfigurationException;

import java.io.IOException;
import java.io.InputStream;
import java.net.SocketTimeoutException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.List;
import java.util.concurrent.TimeUnit;

import static com.evolvedbinary.maven.plugins.expath.pkg.repository.Utils.isNotNullOrEmpty;
import static com.evolvedbinary.maven.plugins.expath.pkg.repository.XmlUtils.DOCUMENT_BUILDER_FACTORY;
import static org.apache.http.HttpStatus.SC_OK;

class RemoteExpathPackageRepository {
    private final List<Proxy> proxies;
    private final Log log;
    private final String expathPackageRepositoryUri;
    private final SemanticVersion compatibleProcessorVersion;

    private final PoolingHttpClientConnectionManager poolingHttpClientConnectionManager = new PoolingHttpClientConnectionManager();
    private final RequestConfig httpRequestConfig = RequestConfig.custom()
            .setConnectTimeout(10_000)
            .setSocketTimeout(10_000)
            .setConnectionRequestTimeout(3_000)
            .build();

    RemoteExpathPackageRepository(final Log log, final List<Proxy> proxies, final String expathPackageRepositoryUri, final SemanticVersion compatibleProcessorVersion) {
        this.log = log;
        this.proxies = proxies;
        this.expathPackageRepositoryUri = expathPackageRepositoryUri;
        this.compatibleProcessorVersion = compatibleProcessorVersion;


        poolingHttpClientConnectionManager.setMaxTotal(20);
        poolingHttpClientConnectionManager.setDefaultMaxPerRoute(15);
        poolingHttpClientConnectionManager.setValidateAfterInactivity(15_000);
    }

    @Nullable PackageInfo getPackageInfo(final Package pkg) throws MojoExecutionException {
        log.info("Retrieving package info for " + (isNotNullOrEmpty(pkg.getName()) ? pkg.getName() : pkg.getAbbrev()));
        final String uri = getFindUri(pkg) + "&info=true";
        try {
            @Nullable final Proxy proxy = MojoUtils.getProxyForUrl(proxies, uri);

            final CloseableHttpClient client = buildHttpClient(proxy);
            final Executor executor = Executor.newInstance(client);

            final Request request = buildGetRequest(proxy, uri);

            final HttpResponse response = executor.execute(request).returnResponse();
            if (response.getStatusLine().getStatusCode() != SC_OK) {
                log.error("Received HTTP " + response.getStatusLine().getStatusCode() + " when trying to access: " + uri);
                return null;
            }

            final DocumentBuilder builder = DOCUMENT_BUILDER_FACTORY.newDocumentBuilder();
            try (final InputStream is = response.getEntity().getContent()) {
                final Document document = builder.parse(is);
                @Nullable final Element root = document.getDocumentElement();
                if (root == null || !root.getLocalName().equals("found")) {
                    log.error("Received package info from server is invalid for URI: " + uri);
                    return null;
                }

                final String sha256 = root.getAttribute("sha256");
                final String version = root.getAttribute("version");
                final String path = root.getAttribute("path");

                return new PackageInfo(sha256, version, path);
            }
        } catch (final ConnectTimeoutException e) {
            log.error("Timed out whilst trying to connect to server at URI: " + uri);
            return null;

        } catch (final SocketTimeoutException e) {
            log.error("Timed out whilst awaiting response from server at URI: " + uri);
            return null;

        } catch (final IOException | ParserConfigurationException | SAXException e) {
            throw new MojoExecutionException(e.getMessage(), e);
        }
    }

    private String getFindUri(final Package pkg) {
        final StringBuilder builder = new StringBuilder(expathPackageRepositoryUri);

        builder.append("/find?processor=");
        builder.append(compatibleProcessorVersion.toString());

        if (isNotNullOrEmpty(pkg.getName())) {
            builder.append("&name=");
            builder.append(pkg.getName());
        }

        if (isNotNullOrEmpty(pkg.getAbbrev())) {
            builder.append("&abbrev=");
            builder.append(pkg.getAbbrev());
        }

        if (isNotNullOrEmpty(pkg.getVersion())) {
            builder.append("&version=");
            builder.append(pkg.getVersion());
        }

        if (isNotNullOrEmpty(pkg.getSemanticVersion())) {
            builder.append("&semver=");
            builder.append(pkg.getSemanticVersion());
        }

        if (isNotNullOrEmpty(pkg.getSemanticVersionMin())) {
            builder.append("&semver-min=");
            builder.append(pkg.getSemanticVersionMin());
        }

        if (isNotNullOrEmpty(pkg.getSemanticVersionMax())) {
            builder.append("&semver-max=");
            builder.append(pkg.getSemanticVersionMax());
        }

        return builder.toString();
    }

    Path downloadPackage(final PackageInfo pkgInfo) throws MojoExecutionException {
        try {
            final String uri = getPackageUri(pkgInfo);
            @Nullable final Proxy proxy = MojoUtils.getProxyForUrl(proxies, uri);

            final CloseableHttpClient client = buildHttpClient(proxy);
            final Executor executor = Executor.newInstance(client);

            log.info("Downloading " + uri);
            final Request request = buildGetRequest(proxy, uri);
            final HttpResponse response = executor.execute(request).returnResponse();
            if (response.getStatusLine().getStatusCode() != SC_OK) {
                log.error("Received HTTP " + response.getStatusLine().getStatusCode() + " when trying to access: " + uri);
                throw new MojoExecutionException("Unable to download package: " + pkgInfo.getPath());
            }

            final Path tmpFile = Files.createTempFile(pkgInfo.getPath(), ".tmp");
            try (final InputStream is = response.getEntity().getContent()) {
                Files.copy(is, tmpFile, StandardCopyOption.REPLACE_EXISTING);
                return tmpFile;
            }
        } catch (final IOException e) {
            throw new MojoExecutionException(e.getMessage(), e);
        }
    }

    String getPackageUri(final PackageInfo pkgInfo) {
        final StringBuilder builder = new StringBuilder(expathPackageRepositoryUri);
        builder.append("/public/");
        builder.append(pkgInfo.getPath());
        return builder.toString();
    }

    private CloseableHttpClient buildHttpClient(@Nullable final Proxy proxy) {
        final HttpClientBuilder clientBuilder = HttpClients
                .custom()
                .setConnectionManager(poolingHttpClientConnectionManager)
                .setDefaultRequestConfig(httpRequestConfig)
                .evictIdleConnections(30, TimeUnit.SECONDS)
                .evictExpiredConnections();

        if (proxy != null && isNotNullOrEmpty(proxy.getUsername())) {
            final CredentialsProvider credentialsProvider = new BasicCredentialsProvider();
            credentialsProvider.setCredentials(
                    new AuthScope(proxy.getHost(), proxy.getPort()),
                    new UsernamePasswordCredentials(proxy.getUsername(), proxy.getPassword())
            );
            clientBuilder.setDefaultCredentialsProvider(credentialsProvider);
        }

        return clientBuilder.build();
    }

    private Request buildGetRequest(@Nullable final Proxy proxy, final String uri) {
        Request request = Request.Get(uri);
        if (proxy != null) {
            final HttpHost proxyHttpHost = new HttpHost(proxy.getHost(), proxy.getPort());
            request = request.viaProxy(proxyHttpHost);
        }
        return request;
    }
}
