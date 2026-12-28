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

import javax.annotation.Nullable;
import java.io.File;
import java.io.IOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.util.List;
import java.util.Optional;

import static com.evolvedbinary.maven.plugins.expath.pkg.repository.Utils.isNotNullOrEmpty;
import static com.evolvedbinary.maven.plugins.expath.pkg.repository.Utils.isNullOrEmpty;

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

    /**
     * Connector to a Remote EXPath Package Repository which is lazily instantiated by {@link #getRemoteExpathPackageRepository(SemanticVersion)} on demand.
     */
    @Nullable private RemoteExpathPackageRepository remoteExpathPackageRepository = null;


    @Override
    public void execute() throws MojoExecutionException, MojoFailureException {
        final SemanticVersion compatibleProcessorVersion = getCompatibleProcessorVersion();

        for (final Package pkg : packages) {
            if (isNullOrEmpty(pkg.getName()) && isNullOrEmpty(pkg.getAbbrev())) {
                throw new MojoFailureException("Each configured package must have a `name` or `abbrev`");
            }

            getLog().info("Attempting to resolve package: " + pkg.toString());

            final Path pkgInstancePath = resolvePackage(pkg, compatibleProcessorVersion);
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

    private SemanticVersion getCompatibleProcessorVersion() throws MojoFailureException {
        if (isNullOrEmpty(elementalVersion) && isNullOrEmpty(existDbVersion)) {
            getLog().warn("Either the elementalVersion of existDbVersion (deprecated) configuration parameter should be set!");
        }

        if (isNotNullOrEmpty(elementalExistDbPkgCompatibleVersion) && isNullOrEmpty(elementalVersion)) {
            getLog().error("When the elementalExistDbPkgCompatibleVersion configuration parameter is set, elementalVersion configuration parameter must also be set!");
            throw new MojoFailureException("Configuration parameter elementalExistDbPkgCompatibleVersion was set, but elementalVersion was not");
        }

        final String compatibleProcessorVersionStr;
        final String compatibleProcessorVersionStrParamOrigin;
        if (isNotNullOrEmpty(elementalVersion)) {
            if (isNullOrEmpty(elementalExistDbPkgCompatibleVersion)) {
                getLog().info("Using Elemental EXPath Package compatibility version: " + elementalVersion);
                compatibleProcessorVersionStr = elementalVersion;
                compatibleProcessorVersionStrParamOrigin = "elementalVersion";
            } else {
                getLog().warn("Using eXist-db EXPath Package compatibility version: " + elementalExistDbPkgCompatibleVersion + " for Elemental version: " + elementalVersion);
                compatibleProcessorVersionStr = elementalExistDbPkgCompatibleVersion;
                compatibleProcessorVersionStrParamOrigin = "elementalExistDbPkgCompatibleVersion";
            }
        } else {
            getLog().warn("Deprecated - Using eXist-db EXPath Package compatibility version: " + existDbVersion);
            compatibleProcessorVersionStr = existDbVersion;
            compatibleProcessorVersionStrParamOrigin = "existDbVersion";
        }

        try {
            return SemanticVersion.parse(compatibleProcessorVersionStr);
        } catch (final IllegalArgumentException e) {
            getLog().error("When the " + compatibleProcessorVersionStrParamOrigin + " configuration parameter is set, it must be a valid Semantic Version 2.0.0 version");
            throw new MojoFailureException("The " + compatibleProcessorVersionStrParamOrigin + " parameter is not a valid Semantic Version 2.0.0 version");
        }
    }

    private Path resolvePackage(final Package pkg, final SemanticVersion compatibleProcessorVersion) throws MojoExecutionException, MojoFailureException {
        final Path outputDirectoryPath = outputDirectory.toPath();
        try {
            @Nullable final CacheManager cacheManager;
            if (cache) {
                final Path cacheDir = Optional.ofNullable(cacheDirectory).map(File::toPath)
                        .orElseGet(() -> Paths.get(this.session.getLocalRepository().getBasedir()).resolve(".cache").resolve("expath-package-repository-plugin"));
                getLog().debug("Cache is: " + cacheDir.toAbsolutePath().toString());
                Files.createDirectories(cacheDir);
                cacheManager = new CacheManager(cacheDir, getLog());
            } else {
                cacheManager = null;
            }

            @Nullable final PackageInfo pkgInfo = offline || session.isOffline() ? null : getRemoteExpathPackageRepository(compatibleProcessorVersion).getPackageInfo(pkg);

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

            path = getRemoteExpathPackageRepository(compatibleProcessorVersion).downloadPackage(pkgInfo);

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

    String getRepoUri() {
        return repoUri;
    }

    RemoteExpathPackageRepository getRemoteExpathPackageRepository(final SemanticVersion compatibleProcessorVersion) {
        if (remoteExpathPackageRepository == null) {
            final List<Proxy> proxies = MojoUtils.getProxies(session, decrypter);
            remoteExpathPackageRepository = new RemoteExpathPackageRepository(getLog(), proxies, getRepoUri(), compatibleProcessorVersion);
        }
        return remoteExpathPackageRepository;
    }
}
