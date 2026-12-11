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
import org.apache.maven.execution.MavenSession;
import org.apache.maven.plugin.AbstractMojo;
import org.apache.maven.plugin.MojoExecutionException;
import org.apache.maven.plugin.MojoFailureException;
import org.apache.maven.plugins.annotations.Component;
import org.apache.maven.plugins.annotations.LifecyclePhase;
import org.apache.maven.plugins.annotations.Mojo;
import org.apache.maven.plugins.annotations.Parameter;
import org.apache.maven.project.MavenProject;
import org.apache.maven.settings.Proxy;
import org.apache.maven.settings.crypto.SettingsDecrypter;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.xml.sax.SAXException;

import javax.annotation.Nullable;
import javax.xml.parsers.DocumentBuilder;
import javax.xml.parsers.ParserConfigurationException;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.net.SocketTimeoutException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.TimeUnit;

import static com.evolvedbinary.maven.plugins.expath.pkg.repository.Utils.isNotNullOrEmpty;
import static com.evolvedbinary.maven.plugins.expath.pkg.repository.Utils.isNullOrEmpty;
import static org.apache.http.HttpStatus.SC_OK;
import static com.evolvedbinary.maven.plugins.expath.pkg.repository.XmlUtils.DOCUMENT_BUILDER_FACTORY;

@Mojo(name = "resolve", defaultPhase = LifecyclePhase.GENERATE_SOURCES, threadSafe = true, requiresProject = false)
public class ResolveMojo extends AbstractMojo {

    @Parameter(defaultValue = "${project}", readonly = true, required = false)
    @Nullable private MavenProject project;

    @Parameter(defaultValue = "http://exist-db.org/exist/apps/public-repo", required = false)
    private String repoUri;

    /**
     * @deprecated Use {@link #elementalVersion} instead.
     */
    @Deprecated
    @Parameter(required = false)
    @Nullable private String existDbVersion;

    @Parameter(required = false)
    @Nullable private String elementalVersion;

    @Parameter(required = false)
    @Nullable private String elementalExistDbPkgCompatibleVersion;

    @Parameter(defaultValue = "true", required = false)
    private boolean cache;

    @Parameter(defaultValue = "${project.build.directory}/xars", required = true)
    private File outputDirectory;

    /**
     * The directory to use as a cache. Default is
     * ${local-repo}/.cache/maven-download-plugin
     */
    @Parameter(required = false)
    @Nullable private File cacheDirectory;

    @Parameter(required = true)
    private List<Package> packages;

    @Parameter(property = "xar.resolve.offline", defaultValue = "false", required = false)
    private boolean offline;

    @Parameter(property = "session")
    private MavenSession session;

    @Component(role = SettingsDecrypter.class)
    private SettingsDecrypter decrypter;

    private final PoolingHttpClientConnectionManager poolingHttpClientConnectionManager = new PoolingHttpClientConnectionManager();
    private final RequestConfig httpRequestConfig = RequestConfig.custom()
        .setConnectTimeout(10_000)
        .setSocketTimeout(10_000)
        .setConnectionRequestTimeout(3_000)
        .build();

    /**
     * List of proxies which is lazily instantiated by {@link #getProxies()}.
     */
    private @Nullable List<Proxy> proxies = null;


    public ResolveMojo() {
        poolingHttpClientConnectionManager.setMaxTotal(20);
        poolingHttpClientConnectionManager.setDefaultMaxPerRoute(15);
        poolingHttpClientConnectionManager.setValidateAfterInactivity(15_000);
    }

    @Override
    public void execute() throws MojoExecutionException, MojoFailureException {
        if (isNullOrEmpty(elementalVersion) && isNullOrEmpty(existDbVersion)) {
            getLog().warn("Either the elementalVersion of existDbVersion (deprecated) configuration parameter should be set!");
        }

        if (isNotNullOrEmpty(elementalExistDbPkgCompatibleVersion) && isNullOrEmpty(elementalVersion)) {
            getLog().error("When the elementalExistDbPkgCompatibleVersion configuration parameter is set, elementalVersion configuration parameter must also be set!");
            throw new MojoFailureException("Configuration parameter elementalExistDbPkgCompatibleVersion was set, but elementalVersion was not");
        }

        for (final Package pkg : packages) {
            if (isNullOrEmpty(pkg.getName()) && isNullOrEmpty(pkg.getAbbrev())) {
                throw new MojoFailureException("Each configured package must have a `name` or `abbrev`");
            }

            getLog().info("Attempting to resolve package: " + pkg.toString());

            final Path pkgInstancePath = resolvePackage(pkg);
            final String pkgInstancePathAbsolute = pkgInstancePath.normalize().toAbsolutePath().toString();
            getLog().info("Wrote package: " + pkg.toString() + " to: " + pkgInstancePathAbsolute);

            if (project != null) {

                @Nullable final String fileNamePropertyName = pkg.getSetFileNamePropertyName();
                if (isNotNullOrEmpty(fileNamePropertyName)) {
                    final String pkgInstanceFileName = pkgInstancePath.getFileName().toString();
                    project.getProperties().setProperty(fileNamePropertyName, pkgInstanceFileName);
                    getLog().debug("Set property: " + fileNamePropertyName + "=" + pkgInstanceFileName);
                }

                @Nullable final String pathPropertyName = pkg.getSetPathPropertyName();
                if (isNotNullOrEmpty(pathPropertyName)) {
                    project.getProperties().setProperty(pathPropertyName, pkgInstancePathAbsolute);
                    getLog().debug("Set property: " + pathPropertyName + "=" + pkgInstancePathAbsolute);
                }
            }
        }
    }

    private Path resolvePackage(final Package pkg) throws MojoExecutionException, MojoFailureException {
        final Path outputDirectoryPath = outputDirectory.toPath();
        try {
            final CacheManager cacheManager;
            if (cache) {
                final Path cacheDir = Optional.ofNullable(cacheDirectory).map(File::toPath)
                        .orElseGet(() -> Paths.get(this.session.getLocalRepository().getBasedir()).resolve(".cache").resolve("expath-package-repository-plugin"));
                getLog().debug("Cache is: " + cacheDir.toAbsolutePath().toString());
                Files.createDirectories(cacheDir);
                cacheManager = new CacheManager(cacheDir, getLog());
            } else {
                cacheManager = null;
            }

            @Nullable final PackageInfo pkgInfo = offline || session.isOffline() ? null : getPackageInfo(pkg);

            @Nullable Path path = cacheManager != null ? cacheManager.get(pkg, pkgInfo) : null;
            if (path != null) {
                if (!Files.exists(outputDirectoryPath)) {
                    Files.createDirectories(outputDirectoryPath);
                }
                final Path cachedPath = path;
                path = Files.copy(path, outputDirectoryPath.resolve(path.getFileName()), StandardCopyOption.REPLACE_EXISTING);
                if (pkgInfo == null) {
                    if (offline || session.isOffline()) {
                        getLog().warn("ResolveMojo is operating in offline mode, so package version could not be checked with remote repo!");
                    } else {
                        getLog().warn("Could not check version with remote repo, no remote info available!");
                    }
                }
                getLog().info("Resolved package from cache: " + pkg.toString());
                return path;
            }

            if (offline || session.isOffline()) {
                throw new MojoFailureException("Cannot resolve packages from remote when in offline mode.");
            }

            path = downloadPackage(pkgInfo);

            // validate the checksum of the downloaded file
            final String pathChecksum = FileUtils.sha256(path);
            if (!pkgInfo.getSha256().equals(pathChecksum)) {
                throw new MojoFailureException("Downloaded file does not match PackageInfo checksum: expected=" + pkgInfo.getSha256() + ", actual=" + pathChecksum);
            }

            getLog().info("Resolved package from server: " + pkg.toString());

            if (!Files.exists(outputDirectoryPath)) {
                Files.createDirectories(outputDirectoryPath);
            }
            path = moveFile(path, outputDirectoryPath.resolve(pkgInfo.getPath()));

            if (cacheManager != null) {
                cacheManager.put(pkg, pkgInfo, path);
                getLog().debug("Cached package: " + pkg.toString());
            }

            return path;

        } catch (final IOException e) {
            throw new MojoExecutionException(e.getMessage(), e);
        }
    }

    private Path moveFile(final Path source, final Path target) throws IOException {
        try {
            return Files.move(source, target, StandardCopyOption.ATOMIC_MOVE);
        } catch (AtomicMoveNotSupportedException notSupported) {
            getLog().debug("Atomic move from: " + source + " to " + target + " failed. Retrying with non-atomic move...");
            return Files.move(source, target, StandardCopyOption.REPLACE_EXISTING);
        }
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

    private @Nullable PackageInfo getPackageInfo(final Package pkg) throws MojoExecutionException {
        getLog().info("Retrieving package info for " + (isNotNullOrEmpty(pkg.getName()) ? pkg.getName() : pkg.getAbbrev()));
        final String uri = getFindUri(pkg) + "&info=true";
        try {
            @Nullable final Proxy proxy = MojoUtils.getProxyForUrl(getProxies(), uri);

            final CloseableHttpClient client = buildHttpClient(proxy);
            final Executor executor = Executor.newInstance(client);

            final Request request = buildGetRequest(proxy, uri);

            final HttpResponse response = executor.execute(request).returnResponse();
            if (response.getStatusLine().getStatusCode() != SC_OK) {
                getLog().error("Received HTTP " + response.getStatusLine().getStatusCode() + " when trying to access: " + uri);
                return null;
            }

            final DocumentBuilder builder = DOCUMENT_BUILDER_FACTORY.newDocumentBuilder();
            try (final InputStream is = response.getEntity().getContent()) {
                final Document document = builder.parse(is);
                final Element root = document.getDocumentElement();
                if (root == null || !root.getLocalName().equals("found")) {
                    getLog().error("Received package info from server is invalid for URI: " + uri);
                    return null;
                }

                final String sha256 = root.getAttribute("sha256");
                final String version = root.getAttribute("version");
                final String path = root.getAttribute("path");

                return new PackageInfo(sha256, version, path);
            }
        } catch (final ConnectTimeoutException e) {
            getLog().error("Timed out whilst trying to connect to server at URI: " + uri);
            return null;

        } catch (final SocketTimeoutException e) {
            getLog().error("Timed out whilst awaiting response from server at URI: " + uri);
            return null;

        } catch (final IOException | ParserConfigurationException | SAXException e) {
            throw new MojoExecutionException(e.getMessage(), e);
        }
    }

    private String getFindUri(final Package pkg) {
        final StringBuilder builder = new StringBuilder();
        builder.append(getRepoUri());
        builder.append("/find?processor=");
        if (isNotNullOrEmpty(elementalVersion)) {
            if (isNullOrEmpty(elementalExistDbPkgCompatibleVersion)) {
                getLog().info("Using Elemental EXPath Package compatibility version: " + elementalVersion);
                builder.append(elementalVersion);
            } else {
                getLog().warn("Using eXist-db EXPath Package compatibility version: " + elementalExistDbPkgCompatibleVersion + " for Elemental version: " + elementalVersion);
                builder.append(elementalExistDbPkgCompatibleVersion);
            }
        } else {
            getLog().warn("Deprecated - Using eXist-db EXPath Package compatibility version: " + existDbVersion);
            builder.append(existDbVersion);
        }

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

    private Path downloadPackage(final PackageInfo pkgInfo) throws MojoExecutionException {
        try {
            final String uri = getPackageUri(pkgInfo);
            @Nullable final Proxy proxy = MojoUtils.getProxyForUrl(getProxies(), uri);

            final CloseableHttpClient client = buildHttpClient(proxy);
            final Executor executor = Executor.newInstance(client);

            getLog().info("Downloading " + uri);
            final Request request = buildGetRequest(proxy, uri);
            final HttpResponse response = executor.execute(request).returnResponse();
            if (response.getStatusLine().getStatusCode() != SC_OK) {
                getLog().error("Received HTTP " + response.getStatusLine().getStatusCode() + " when trying to access: " + uri);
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
        final StringBuilder builder = new StringBuilder();
        builder.append(getRepoUri());
        builder.append("/public/");
        builder.append(pkgInfo.getPath());
        return builder.toString();
    }

    String getRepoUri() {
        return repoUri;
    }

    private List<Proxy> getProxies() {
        if (proxies == null) {
            this.proxies = MojoUtils.getProxies(session, decrypter);
        }
        return proxies;
    }
}
