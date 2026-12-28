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

import org.apache.maven.plugin.logging.Log;

import javax.annotation.Nullable;
import javax.xml.parsers.ParserConfigurationException;
import javax.xml.transform.TransformerException;
import javax.xml.transform.stream.StreamResult;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.channels.FileLock;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static com.evolvedbinary.maven.plugins.expath.pkg.repository.FileUtils.sha256;
import static com.evolvedbinary.maven.plugins.expath.pkg.repository.PackageInfo.METADATA_FILE_EXTENSION;
import static com.evolvedbinary.maven.plugins.expath.pkg.repository.Utils.nullIfEmpty;

class CacheManager {
    private final Path dir;
    private final Log log;

    CacheManager(final Path dir, final Log log) {
        this.dir = dir;
        this.log = log;
    }

    /**
     * Get the path of a package from the cache.
     *
     * @param pkg the package to retrieve from the cache.
     * @param pkgInfo the latest info about the package, or null if not available.
     *
     * @return the path of the package in the cache, or null if not available
     *
     */
    public @Nullable Path get(final Package pkg, final @Nullable PackageInfo pkgInfo) throws IOException {
        @Nullable final SemanticVersionAndPath cachedVersion = getVersionFromCache(pkg);
        if (cachedVersion == null) {
            return null;
        }

        if (pkgInfo != null) {
            final SemanticVersion pkgInfoVersion = SemanticVersion.parse(pkgInfo.getVersion());

            if (cachedVersion.semanticVersion.compareTo(pkgInfoVersion) != 0) {
                // the version from the cache is not the latest/correct
                return null;
            }

            //
            if (!sha256(cachedVersion.path).equals(pkgInfo.getSha256())) {
                // sha256 does not match!
                log.warn("SHA-256 checksum of " + cachedVersion.path.getFileName() + " does not match remote server version, cached version will be refreshed...");
                return null;
            }
        }

        return cachedVersion.path;
    }

    private @Nullable SemanticVersionAndPath getVersionFromCache(final Package pkg) throws IOException {
        final List<PackageInfo> cachedPackageInfos = PackageDb.findPackageInfos(dir, getAbbrevAndOrName(pkg));
        if (cachedPackageInfos.isEmpty()) {
            return null;
        }

        @Nullable final SemanticVersion pkgVersion = pkg.getVersion() != null ? SemanticVersion.parse(pkg.getVersion()) : null;
        @Nullable final SemanticVersion pkgSemanticVersion = pkg.getSemanticVersion() != null ? SemanticVersion.parse(pkg.getSemanticVersion()) : null;
        @Nullable final SemanticVersion pkgSemanticVersionMin = pkg.getSemanticVersionMin() != null ? SemanticVersion.parse(pkg.getSemanticVersionMin()) : null;
        @Nullable final SemanticVersion pkgSemanticVersionMax = pkg.getSemanticVersionMax() != null ? SemanticVersion.parse(pkg.getSemanticVersionMax()) : null;

        SemanticVersion latestVersion = SemanticVersion.parse("0.0.0");
        @Nullable Path latestVersionPath = null;

        for (final PackageInfo cachedPackageInfo : cachedPackageInfos) {

            final SemanticVersion filePackageVersion = SemanticVersion.parse(cachedPackageInfo.getVersion());

            /* check the filePackageVersion against pkg, if no version specified in pkg then get the latest */

            if (pkgVersion != null) {
                if (pkgVersion.compareTo(filePackageVersion) == 0) {
                    return new SemanticVersionAndPath(filePackageVersion, dir.resolve(cachedPackageInfo.getPath()));
                }

            } else if (pkgSemanticVersion != null) {
                if (pkgSemanticVersion.compareTo(filePackageVersion) == 0) {
                    return new SemanticVersionAndPath(filePackageVersion, dir.resolve(cachedPackageInfo.getPath()));
                }

            } else if (pkgSemanticVersionMin != null) {
                if (pkgSemanticVersionMin.compareTo(filePackageVersion) <= 0 && filePackageVersion.compareTo(latestVersion) > 0) {
                    latestVersion = filePackageVersion;
                    latestVersionPath = dir.resolve(cachedPackageInfo.getPath());
                }

            } else if (pkgSemanticVersionMax != null) {
                if (pkgSemanticVersionMax.compareTo(filePackageVersion) >= 0 && filePackageVersion.compareTo(latestVersion) > 0) {
                    latestVersion = filePackageVersion;
                    latestVersionPath = dir.resolve(cachedPackageInfo.getPath());
                }

            } else {
                if (filePackageVersion.compareTo(latestVersion) > 0) {
                    latestVersion = filePackageVersion;
                    latestVersionPath = dir.resolve(cachedPackageInfo.getPath());
                }
            }
        }

        if (latestVersionPath == null) {
            return null;
        }

        return new SemanticVersionAndPath(latestVersion, latestVersionPath);
    }

    public void put(final Package pkg, final PackageInfo pkgInfo, final Path path) throws IOException {
        final Path destFile = dir.resolve(path.getFileName());
        try (final FileOutputStream os = new FileOutputStream(destFile.toFile(), false)) {
            final FileLock lock = os.getChannel().lock();
            try {
                Files.copy(path, os);
                serialize(pkgInfo, destFile.resolveSibling(destFile.getFileName().toString() + METADATA_FILE_EXTENSION));
            } finally {
                lock.close();
            }
        }
        PackageDb.addPackageInfo(dir, getAbbrevAndOrName(pkg), pkgInfo);
    }

    static PackageAbbrevAndOrName getAbbrevAndOrName(final Package pkg) {
        @Nullable final String abbrev = nullIfEmpty(pkg.getAbbrev());
        @Nullable final String name = nullIfEmpty(pkg.getName());
        return new PackageAbbrevAndOrName(abbrev, name);
    }

    private void serialize(final PackageInfo pkgInfo, final Path path) throws IOException {
        try {
            final StreamResult result = new StreamResult(path.toString());
            pkgInfo.serialize(result);
        } catch (final ParserConfigurationException | TransformerException e) {
            throw new IOException(e);
        }
    }
}
