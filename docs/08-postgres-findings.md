# PostgreSQL 17.12 finding inventory

Trivy 0.77.0 compared the baseline and final synthetic PostgreSQL images on Linux arm64 with database updates disabled. The main [security assessment](08-automation.md#postgresql-17-remediation) describes the decisions and vendor cross-checks.

Each row groups a scanner identifier. The package list retains every baseline match, including binary-package repeats from one Debian source advisory. Parentheses give baseline versions and runtime context. G is the bundled gosu startup helper, L is a server-linked or transitive library, T is startup or OS utility context, and O is another installed package with execution or reachability unverified. Linkage or installation alone does not establish that an application request exercises an affected function.

The advisory status and fixed version are the source data Trivy reported. The status fixed denotes an identified upstream or distro fix. The baseline image remained affected. A dash means the scan did not supply a compatible fix. Severity is scanner severity with its source where supplied. The final column names the baseline package matches cleared from the patched image.

| Advisory identifier | Affected baseline packages and context | Trivy severity | Advisory source, status and fixed version | Cleared packages |
| --- | --- | --- | --- | --- |
| CVE-2005-2541 | tar (1.35+dfsg-3.1, O) | LOW (debian) | debian, affected, — | — |
| CVE-2007-5686 | login.defs, passwd (1:4.17.4-2, T) | LOW (debian) | debian, affected, — | — |
| CVE-2010-4756 | libc-bin (2.41-12+deb13u5, T); libc-l10n, locales (2.41-12+deb13u5, O); libc6 (2.41-12+deb13u5, L) | LOW (debian) | debian, affected, — | — |
| CVE-2011-3374 | apt, libapt-pkg7.0 (3.0.4, O) | LOW (debian) | debian, affected, — | — |
| CVE-2011-3389 | libgnutls30t64 (3.8.9-3+deb13u4, O) | LOW (debian) | debian, affected, — | — |
| CVE-2011-4116 | libperl5.40, perl, perl-base, perl-modules-5.40 (5.40.1-6+deb13u1, O) | LOW (debian) | debian, affected, — | — |
| CVE-2013-4392 | libsystemd-shared, libsystemd0, libudev1, systemd (257.13-1~deb13u1, O) | LOW (debian) | debian, affected, — | — |
| CVE-2015-3276 | libldap2 (2.6.10+dfsg-1, L) | LOW (debian) | debian, affected, — | — |
| CVE-2015-9019 | libxslt1.1 (1.1.35-1.2+deb13u3, O) | LOW (debian) | debian, affected, — | — |
| CVE-2017-14159 | libldap2 (2.6.10+dfsg-1, L) | LOW (debian) | debian, affected, — | — |
| CVE-2017-17740 | libldap2 (2.6.10+dfsg-1, L) | LOW (debian) | debian, affected, — | — |
| CVE-2017-18018 | coreutils (9.7-3, T) | LOW (debian) | debian, affected, — | — |
| CVE-2018-20796 | libc-bin (2.41-12+deb13u5, T); libc-l10n, locales (2.41-12+deb13u5, O); libc6 (2.41-12+deb13u5, L) | LOW (debian) | debian, affected, — | — |
| CVE-2018-5709 | libgssapi-krb5-2, libk5crypto3, libkrb5-3, libkrb5support0 (1.21.3-5+deb13u2, L) | LOW (debian) | debian, affected, — | — |
| CVE-2018-6829 | libgcrypt20 (1.11.0-7+deb13u1, O) | LOW (debian) | debian, affected, — | — |
| CVE-2019-1010022 | libc-bin (2.41-12+deb13u5, T); libc-l10n, locales (2.41-12+deb13u5, O); libc6 (2.41-12+deb13u5, L) | LOW (debian) | debian, affected, — | — |
| CVE-2019-1010023 | libc-bin (2.41-12+deb13u5, T); libc-l10n, locales (2.41-12+deb13u5, O); libc6 (2.41-12+deb13u5, L) | LOW (debian) | debian, affected, — | — |
| CVE-2019-1010024 | libc-bin (2.41-12+deb13u5, T); libc-l10n, locales (2.41-12+deb13u5, O); libc6 (2.41-12+deb13u5, L) | LOW (debian) | debian, affected, — | — |
| CVE-2019-1010025 | libc-bin (2.41-12+deb13u5, T); libc-l10n, locales (2.41-12+deb13u5, O); libc6 (2.41-12+deb13u5, L) | LOW (debian) | debian, affected, — | — |
| CVE-2019-9192 | libc-bin (2.41-12+deb13u5, T); libc-l10n, locales (2.41-12+deb13u5, O); libc6 (2.41-12+deb13u5, L) | LOW (debian) | debian, affected, — | — |
| CVE-2020-15719 | libldap2 (2.6.10+dfsg-1, L) | LOW (debian) | debian, affected, — | — |
| CVE-2021-45346 | libsqlite3-0 (3.46.1-7+deb13u2, O) | LOW (debian) | debian, affected, — | — |
| CVE-2022-0563 | bsdutils (1:2.41.5-0+deb13u1, O); libblkid1, liblastlog2-2, libmount1, libsmartcols1, libuuid1, mount, util-linux (2.41.5-0+deb13u1, O); login (1:4.16.0-2+really2.41.5-0+deb13u1, O) | LOW (debian) | debian, affected, — | — |
| CVE-2022-3219 | dirmngr, gpg, gpg-agent, gpgconf, gpgsm (2.4.7-21+deb13u1+b5, O); gnupg, gnupg-l10n (2.4.7-21+deb13u1, O) | LOW (debian) | debian, affected, — | — |
| CVE-2023-31437 | libsystemd-shared, libsystemd0, libudev1, systemd (257.13-1~deb13u1, O) | LOW (debian) | debian, affected, — | — |
| CVE-2023-31438 | libsystemd-shared, libsystemd0, libudev1, systemd (257.13-1~deb13u1, O) | LOW (debian) | debian, affected, — | — |
| CVE-2023-31439 | libsystemd-shared, libsystemd0, libudev1, systemd (257.13-1~deb13u1, O) | LOW (debian) | debian, affected, — | — |
| CVE-2024-2236 | libgcrypt20 (1.11.0-7+deb13u1, O) | LOW (debian) | debian, affected, — | — |
| CVE-2024-26458 | libgssapi-krb5-2, libk5crypto3, libkrb5-3, libkrb5support0 (1.21.3-5+deb13u2, L) | LOW (debian) | debian, affected, — | — |
| CVE-2024-26461 | libgssapi-krb5-2, libk5crypto3, libkrb5-3, libkrb5support0 (1.21.3-5+deb13u2, L) | LOW (debian) | debian, affected, — | — |
| CVE-2024-56433 | login.defs, passwd (1:4.17.4-2, T) | LOW (source unspecified) | debian, affected, — | — |
| CVE-2024-7883 | libllvm19 (1:19.1.7-3+b1, O) | LOW (source unspecified) | debian, will_not_fix, — | — |
| CVE-2025-10911 | libxslt1.1 (1.1.35-1.2+deb13u3, O) | MEDIUM (source unspecified) | debian, fix_deferred, — | — |
| CVE-2025-11731 | libxslt1.1 (1.1.35-1.2+deb13u3, O) | LOW (source unspecified) | debian, affected, — | — |
| CVE-2025-47912 | stdlib (v1.24.6, G) | MEDIUM (source unspecified) | govulndb, fixed, 1.24.8, 1.25.2 | — |
| CVE-2025-5278 | coreutils (9.7-3, T) | LOW (debian) | debian, affected, — | — |
| CVE-2025-58183 | stdlib (v1.24.6, G) | MEDIUM (source unspecified) | govulndb, fixed, 1.24.8, 1.25.2 | — |
| CVE-2025-58185 | stdlib (v1.24.6, G) | MEDIUM (source unspecified) | govulndb, fixed, 1.24.8, 1.25.2 | — |
| CVE-2025-58186 | stdlib (v1.24.6, G) | LOW (source unspecified) | govulndb, fixed, 1.24.8, 1.25.2 | — |
| CVE-2025-58187 | stdlib (v1.24.6, G) | MEDIUM (source unspecified) | govulndb, fixed, 1.24.9, 1.25.3 | — |
| CVE-2025-58188 | stdlib (v1.24.6, G) | MEDIUM (source unspecified) | govulndb, fixed, 1.24.8, 1.25.2 | — |
| CVE-2025-58189 | stdlib (v1.24.6, G) | MEDIUM (source unspecified) | govulndb, fixed, 1.24.8, 1.25.2 | — |
| CVE-2025-6141 | libncursesw6, libtinfo6, ncurses-base, ncurses-bin (6.5+20250216-2, O) | LOW (source unspecified) | debian, affected, — | — |
| CVE-2025-61723 | stdlib (v1.24.6, G) | MEDIUM (source unspecified) | govulndb, fixed, 1.24.8, 1.25.2 | — |
| CVE-2025-61724 | stdlib (v1.24.6, G) | MEDIUM (source unspecified) | govulndb, fixed, 1.24.8, 1.25.2 | — |
| CVE-2025-61725 | stdlib (v1.24.6, G) | MEDIUM (source unspecified) | govulndb, fixed, 1.24.8, 1.25.2 | — |
| CVE-2025-61726 | stdlib (v1.24.6, G) | HIGH (source unspecified) | govulndb, fixed, 1.24.12, 1.25.6 | — |
| CVE-2025-61727 | stdlib (v1.24.6, G) | MEDIUM (source unspecified) | govulndb, fixed, 1.24.11, 1.25.5 | — |
| CVE-2025-61728 | stdlib (v1.24.6, G) | MEDIUM (source unspecified) | govulndb, fixed, 1.24.12, 1.25.6 | — |
| CVE-2025-61729 | stdlib (v1.24.6, G) | HIGH (source unspecified) | govulndb, fixed, 1.24.11, 1.25.5 | — |
| CVE-2025-61730 | stdlib (v1.24.6, G) | MEDIUM (source unspecified) | govulndb, fixed, 1.24.12, 1.25.6 | — |
| CVE-2025-68121 | stdlib (v1.24.6, G) | CRITICAL (nvd) | govulndb, fixed, 1.24.13, 1.25.7, 1.26.0-rc.3 | — |
| CVE-2025-68972 | dirmngr, gpg, gpg-agent, gpgconf, gpgsm (2.4.7-21+deb13u1+b5, O); gnupg, gnupg-l10n (2.4.7-21+deb13u1, O) | MEDIUM (nvd) | debian, affected, — | — |
| CVE-2025-69720 | libncursesw6, libtinfo6, ncurses-base, ncurses-bin (6.5+20250216-2, O) | HIGH (nvd) | debian, affected, — | — |
| CVE-2025-70873 | libsqlite3-0 (3.46.1-7+deb13u2, O) | LOW (debian) | debian, affected, — | — |
| CVE-2026-100290 | libc-bin (2.41-12+deb13u5, T); libc-l10n, locales (2.41-12+deb13u5, O); libc6 (2.41-12+deb13u5, L) | LOW (source unspecified) | debian, affected, — | — |
| CVE-2026-102010 | gcc-14-base, libgcc-s1, libstdc++6 (14.2.0-19, O) | MEDIUM (source unspecified) | debian, affected, — | — |
| CVE-2026-102473 | dash (0.5.12-12, O) | LOW (debian) | debian, affected, — | — |
| CVE-2026-102474 | dash (0.5.12-12, O) | LOW (debian) | debian, affected, — | — |
| CVE-2026-105712 | dirmngr, gpg, gpg-agent, gpgconf, gpgsm (2.4.7-21+deb13u1+b5, O); gnupg, gnupg-l10n (2.4.7-21+deb13u1, O) | LOW (source unspecified) | debian, affected, — | — |
| CVE-2026-107161 | libsasl2-2, libsasl2-modules-db (2.1.28+dfsg1-9, O) | MEDIUM (source unspecified) | debian, affected, — | — |
| CVE-2026-107493 | libssl3t64 (3.5.9-1~deb13u1, L); openssl, openssl-provider-legacy (3.5.9-1~deb13u1, O) | LOW (source unspecified) | debian, fixed, 3.5.10-1~deb13u1 | libssl3t64, openssl, openssl-provider-legacy |
| CVE-2026-107494 | libssl3t64 (3.5.9-1~deb13u1, L); openssl, openssl-provider-legacy (3.5.9-1~deb13u1, O) | HIGH (source unspecified) | debian, fixed, 3.5.10-1~deb13u1 | libssl3t64, openssl, openssl-provider-legacy |
| CVE-2026-107496 | libssl3t64 (3.5.9-1~deb13u1, L); openssl, openssl-provider-legacy (3.5.9-1~deb13u1, O) | MEDIUM (source unspecified) | debian, fixed, 3.5.10-1~deb13u1 | libssl3t64, openssl, openssl-provider-legacy |
| CVE-2026-107708 | libgssapi-krb5-2, libk5crypto3, libkrb5-3, libkrb5support0 (1.21.3-5+deb13u2, L) | MEDIUM (source unspecified) | debian, affected, — | — |
| CVE-2026-107778 | libgssapi-krb5-2, libk5crypto3, libkrb5-3, libkrb5support0 (1.21.3-5+deb13u2, L) | MEDIUM (source unspecified) | debian, affected, — | — |
| CVE-2026-111943 | stdlib (v1.24.6, G) | HIGH (source unspecified) | govulndb, fixed, 1.26.10, 1.27.3 | — |
| CVE-2026-114690 | gcc-14-base, libgcc-s1, libstdc++6 (14.2.0-19, O) | MEDIUM (source unspecified) | debian, affected, — | — |
| CVE-2026-114691 | gcc-14-base, libgcc-s1, libstdc++6 (14.2.0-19, O) | MEDIUM (source unspecified) | debian, affected, — | — |
| CVE-2026-115455 | gcc-14-base, libgcc-s1, libstdc++6 (14.2.0-19, O) | MEDIUM (source unspecified) | debian, affected, — | — |
| CVE-2026-115456 | gcc-14-base, libgcc-s1, libstdc++6 (14.2.0-19, O) | LOW (source unspecified) | debian, affected, — | — |
| CVE-2026-115819 | libc-bin (2.41-12+deb13u5, T); libc-l10n, locales (2.41-12+deb13u5, O); libc6 (2.41-12+deb13u5, L) | MEDIUM (source unspecified) | debian, affected, — | — |
| CVE-2026-119371 | libsqlite3-0 (3.46.1-7+deb13u2, O) | MEDIUM (source unspecified) | debian, affected, — | — |
| CVE-2026-119372 | libsqlite3-0 (3.46.1-7+deb13u2, O) | MEDIUM (source unspecified) | debian, affected, — | — |
| CVE-2026-119373 | libsqlite3-0 (3.46.1-7+deb13u2, O) | HIGH (source unspecified) | debian, affected, — | — |
| CVE-2026-119374 | libsqlite3-0 (3.46.1-7+deb13u2, O) | HIGH (source unspecified) | debian, affected, — | — |
| CVE-2026-119375 | libsqlite3-0 (3.46.1-7+deb13u2, O) | MEDIUM (source unspecified) | debian, affected, — | — |
| CVE-2026-119376 | libsqlite3-0 (3.46.1-7+deb13u2, O) | MEDIUM (source unspecified) | debian, affected, — | — |
| CVE-2026-119377 | libsqlite3-0 (3.46.1-7+deb13u2, O) | LOW (nvd) | debian, affected, — | — |
| CVE-2026-119378 | libsqlite3-0 (3.46.1-7+deb13u2, O) | MEDIUM (source unspecified) | debian, affected, — | — |
| CVE-2026-119379 | libsqlite3-0 (3.46.1-7+deb13u2, O) | HIGH (source unspecified) | debian, affected, — | — |
| CVE-2026-119591 | libsqlite3-0 (3.46.1-7+deb13u2, O) | MEDIUM (source unspecified) | debian, affected, — | — |
| CVE-2026-11979 | libxml2 (2.12.7+dfsg+really2.9.14-2.1+deb13u3, L) | LOW (debian) | debian, affected, — | — |
| CVE-2026-120666 | libssl3t64 (3.5.9-1~deb13u1, L); openssl, openssl-provider-legacy (3.5.9-1~deb13u1, O) | LOW (source unspecified) | debian, fixed, 3.5.10-1~deb13u1 | libssl3t64, openssl, openssl-provider-legacy |
| CVE-2026-121481 | libssl3t64 (3.5.9-1~deb13u1, L); openssl, openssl-provider-legacy (3.5.9-1~deb13u1, O) | LOW (source unspecified) | debian, fix_deferred, — | — |
| CVE-2026-121482 | libssl3t64 (3.5.9-1~deb13u1, L); openssl, openssl-provider-legacy (3.5.9-1~deb13u1, O) | MEDIUM (source unspecified) | debian, fixed, 3.5.10-1~deb13u1 | libssl3t64, openssl, openssl-provider-legacy |
| CVE-2026-121757 | libc-bin (2.41-12+deb13u5, T); libc-l10n, locales (2.41-12+deb13u5, O); libc6 (2.41-12+deb13u5, L) | MEDIUM (source unspecified) | debian, affected, — | — |
| CVE-2026-121758 | libc-bin (2.41-12+deb13u5, T); libc-l10n, locales (2.41-12+deb13u5, O); libc6 (2.41-12+deb13u5, L) | MEDIUM (source unspecified) | debian, affected, — | — |
| CVE-2026-124024 | libc-bin (2.41-12+deb13u5, T); libc-l10n, locales (2.41-12+deb13u5, O); libc6 (2.41-12+deb13u5, L) | MEDIUM (source unspecified) | debian, affected, — | — |
| CVE-2026-124709 | libssl3t64 (3.5.9-1~deb13u1, L); openssl, openssl-provider-legacy (3.5.9-1~deb13u1, O) | HIGH (source unspecified) | debian, fixed, 3.5.10-1~deb13u1 | libssl3t64, openssl, openssl-provider-legacy |
| CVE-2026-124851 | libzstd1 (1.5.7+dfsg-1, L); zstd (1.5.7+dfsg-1, O) | HIGH (source unspecified) | debian, fixed, 1.5.7+dfsg-1+deb13u1 | libzstd1, zstd |
| CVE-2026-125709 | gcc-14-base, libgcc-s1, libstdc++6 (14.2.0-19, O) | MEDIUM (source unspecified) | debian, affected, — | — |
| CVE-2026-126765 | libc-bin (2.41-12+deb13u5, T); libc-l10n, locales (2.41-12+deb13u5, O); libc6 (2.41-12+deb13u5, L) | LOW (source unspecified) | debian, affected, — | — |
| CVE-2026-127039 | libgnutls30t64 (3.8.9-3+deb13u4, O) | MEDIUM (source unspecified) | debian, affected, — | — |
| CVE-2026-127040 | libgnutls30t64 (3.8.9-3+deb13u4, O) | MEDIUM (source unspecified) | debian, affected, — | — |
| CVE-2026-127231 | libgnutls30t64 (3.8.9-3+deb13u4, O) | MEDIUM (source unspecified) | debian, affected, — | — |
| CVE-2026-129483 | libsasl2-2, libsasl2-modules-db (2.1.28+dfsg1-9, O) | LOW (debian) | debian, affected, — | — |
| CVE-2026-13573 | libllvm19 (1:19.1.7-3+b1, O) | LOW (debian) | debian, affected, — | — |
| CVE-2026-13574 | libllvm19 (1:19.1.7-3+b1, O) | LOW (debian) | debian, affected, — | — |
| CVE-2026-135901 | login.defs, passwd (1:4.17.4-2, T) | LOW (source unspecified) | debian, fixed, 1:4.17.4-2+deb13u1 | login.defs, passwd |
| CVE-2026-137067 | libxml2 (2.12.7+dfsg+really2.9.14-2.1+deb13u3, L) | MEDIUM (source unspecified) | debian, affected, — | — |
| CVE-2026-137068 | libxml2 (2.12.7+dfsg+really2.9.14-2.1+deb13u3, L) | MEDIUM (source unspecified) | debian, affected, — | — |
| CVE-2026-137069 | libxml2 (2.12.7+dfsg+really2.9.14-2.1+deb13u3, L) | MEDIUM (source unspecified) | debian, affected, — | — |
| CVE-2026-137072 | libxml2 (2.12.7+dfsg+really2.9.14-2.1+deb13u3, L) | MEDIUM (source unspecified) | debian, affected, — | — |
| CVE-2026-137073 | libxml2 (2.12.7+dfsg+really2.9.14-2.1+deb13u3, L) | MEDIUM (source unspecified) | debian, affected, — | — |
| CVE-2026-137074 | libxml2 (2.12.7+dfsg+really2.9.14-2.1+deb13u3, L) | UNKNOWN (source unspecified) | debian, affected, — | — |
| CVE-2026-137075 | libxml2 (2.12.7+dfsg+really2.9.14-2.1+deb13u3, L) | UNKNOWN (source unspecified) | debian, affected, — | — |
| CVE-2026-137082 | libxml2 (2.12.7+dfsg+really2.9.14-2.1+deb13u3, L) | UNKNOWN (source unspecified) | debian, affected, — | — |
| CVE-2026-13757 | libp11-kit0 (0.25.5-3, O) | MEDIUM (source unspecified) | debian, affected, — | — |
| CVE-2026-137898 | libpam-modules, libpam-modules-bin, libpam-runtime, libpam0g (1.7.0-5, O) | LOW (debian) | debian, affected, — | — |
| CVE-2026-15059 | libsystemd-shared, libsystemd0, libudev1, systemd (257.13-1~deb13u1, O) | MEDIUM (source unspecified) | debian, affected, — | — |
| CVE-2026-15534 | libperl5.40, perl, perl-base, perl-modules-5.40 (5.40.1-6+deb13u1, O) | MEDIUM (source unspecified) | debian, fix_deferred, — | — |
| CVE-2026-16742 | libsystemd-shared, libsystemd0, libudev1, systemd (257.13-1~deb13u1, O) | HIGH (source unspecified) | debian, affected, — | — |
| CVE-2026-18477 | tar (1.35+dfsg-3.1, O) | MEDIUM (source unspecified) | debian, affected, — | — |
| CVE-2026-18508 | tar (1.35+dfsg-3.1, O) | MEDIUM (source unspecified) | debian, affected, — | — |
| CVE-2026-18938 | libp11-kit0 (0.25.5-3, O) | MEDIUM (source unspecified) | debian, affected, — | — |
| CVE-2026-22185 | libldap2 (2.6.10+dfsg-1, L) | LOW (debian) | debian, affected, — | — |
| CVE-2026-24882 | dirmngr, gpg, gpg-agent, gpgconf, gpgsm (2.4.7-21+deb13u1+b5, O); gnupg, gnupg-l10n (2.4.7-21+deb13u1, O) | HIGH (nvd) | debian, affected, — | — |
| CVE-2026-25679 | stdlib (v1.24.6, G) | HIGH (source unspecified) | govulndb, fixed, 1.25.8, 1.26.1 | — |
| CVE-2026-27139 | stdlib (v1.24.6, G) | LOW (source unspecified) | govulndb, fixed, 1.25.8, 1.26.1 | — |
| CVE-2026-27142 | stdlib (v1.24.6, G) | MEDIUM (source unspecified) | govulndb, fixed, 1.25.8, 1.26.1 | — |
| CVE-2026-27145 | stdlib (v1.24.6, G) | HIGH (source unspecified) | govulndb, fixed, 1.25.11, 1.26.4 | — |
| CVE-2026-3184 | bsdutils (1:2.41.5-0+deb13u1, O); libblkid1, liblastlog2-2, libmount1, libsmartcols1, libuuid1, mount, util-linux (2.41.5-0+deb13u1, O); login (1:4.16.0-2+really2.41.5-0+deb13u1, O) | MEDIUM (nvd) | debian, affected, — | — |
| CVE-2026-32280 | stdlib (v1.24.6, G) | HIGH (source unspecified) | govulndb, fixed, 1.25.9, 1.26.2 | — |
| CVE-2026-32281 | stdlib (v1.24.6, G) | HIGH (nvd) | govulndb, fixed, 1.25.9, 1.26.2 | — |
| CVE-2026-32282 | stdlib (v1.24.6, G) | MEDIUM (nvd) | govulndb, fixed, 1.25.9, 1.26.2 | — |
| CVE-2026-32283 | stdlib (v1.24.6, G) | HIGH (nvd) | govulndb, fixed, 1.25.9, 1.26.2 | — |
| CVE-2026-32288 | stdlib (v1.24.6, G) | MEDIUM (nvd) | govulndb, fixed, 1.25.9, 1.26.2 | — |
| CVE-2026-32289 | stdlib (v1.24.6, G) | MEDIUM (nvd) | govulndb, fixed, 1.25.9, 1.26.2 | — |
| CVE-2026-33811 | stdlib (v1.24.6, G) | HIGH (nvd) | govulndb, fixed, 1.25.10, 1.26.3 | — |
| CVE-2026-33814 | stdlib (v1.24.6, G) | HIGH (nvd) | govulndb, fixed, 1.25.10, 1.26.3 | — |
| CVE-2026-33818 | stdlib (v1.24.6, G) | HIGH (source unspecified) | govulndb, fixed, 1.25.13, 1.26.6, 1.27.0-rc.3 | — |
| CVE-2026-35190 | libssl3t64 (3.5.9-1~deb13u1, L); openssl, openssl-provider-legacy (3.5.9-1~deb13u1, O) | MEDIUM (source unspecified) | debian, fixed, 3.5.10-1~deb13u1 | libssl3t64, openssl, openssl-provider-legacy |
| CVE-2026-39820 | stdlib (v1.24.6, G) | HIGH (nvd) | govulndb, fixed, 1.25.10, 1.26.3 | — |
| CVE-2026-39821 | stdlib (v1.24.6, G) | HIGH (source unspecified) | govulndb, fixed, 1.25.13, 1.26.6, 1.27.0-rc.3 | — |
| CVE-2026-39822 | stdlib (v1.24.6, G) | HIGH (source unspecified) | govulndb, fixed, 1.25.12, 1.26.5, 1.27.0-rc.2 | — |
| CVE-2026-39823 | stdlib (v1.24.6, G) | MEDIUM (source unspecified) | govulndb, fixed, 1.25.10, 1.26.3 | — |
| CVE-2026-39824 | golang.org/x/sys (v0.1.0, G) | UNKNOWN (source unspecified) | govulndb, fixed, 0.44.0 | — |
| CVE-2026-39825 | stdlib (v1.24.6, G) | MEDIUM (source unspecified) | govulndb, fixed, 1.25.10, 1.26.3 | — |
| CVE-2026-39826 | stdlib (v1.24.6, G) | MEDIUM (source unspecified) | govulndb, fixed, 1.25.10, 1.26.3 | — |
| CVE-2026-39836 | stdlib (v1.24.6, G) | HIGH (nvd) | govulndb, fixed, 1.25.10, 1.26.3 | — |
| CVE-2026-40558 | libperl5.40, perl, perl-base, perl-modules-5.40 (5.40.1-6+deb13u1, O) | UNKNOWN (source unspecified) | debian, affected, — | — |
| CVE-2026-42250 | libbz2-1.0 (1.0.8-6, O) | MEDIUM (source unspecified) | debian, affected, — | — |
| CVE-2026-42499 | stdlib (v1.24.6, G) | HIGH (source unspecified) | govulndb, fixed, 1.25.10, 1.26.3 | — |
| CVE-2026-42504 | stdlib (v1.24.6, G) | HIGH (source unspecified) | govulndb, fixed, 1.25.11, 1.26.4 | — |
| CVE-2026-42505 | stdlib (v1.24.6, G) | MEDIUM (source unspecified) | govulndb, fixed, 1.25.12, 1.26.5, 1.27.0-rc.2 | — |
| CVE-2026-42507 | stdlib (v1.24.6, G) | MEDIUM (source unspecified) | govulndb, fixed, 1.25.11, 1.26.4 | — |
| CVE-2026-50812 | libsqlite3-0 (3.46.1-7+deb13u2, O) | MEDIUM (source unspecified) | debian, affected, — | — |
| CVE-2026-50813 | libsqlite3-0 (3.46.1-7+deb13u2, O) | MEDIUM (source unspecified) | debian, affected, — | — |
| CVE-2026-53910 | diffutils (1:3.10-4, O) | LOW (debian) | debian, affected, — | — |
| CVE-2026-54369 | libacl1 (2.3.2-2+b1, O) | HIGH (source unspecified) | debian, affected, — | — |
| CVE-2026-54370 | libacl1 (2.3.2-2+b1, O) | MEDIUM (source unspecified) | debian, affected, — | — |
| CVE-2026-54371 | libattr1 (1:2.5.2-3, O) | MEDIUM (source unspecified) | debian, affected, — | — |
| CVE-2026-54411 | libpam-modules, libpam-modules-bin, libpam-runtime, libpam0g (1.7.0-5, O) | MEDIUM (source unspecified) | debian, affected, — | — |
| CVE-2026-56391 | coreutils (9.7-3, T) | LOW (debian) | debian, affected, — | — |
| CVE-2026-56392 | coreutils (9.7-3, T) | LOW (debian) | debian, affected, — | — |
| CVE-2026-56853 | stdlib (v1.24.6, G) | HIGH (source unspecified) | govulndb, fixed, 1.25.13, 1.26.6, 1.27.0-rc.3 | — |
| CVE-2026-56857 | stdlib (v1.24.6, G) | LOW (source unspecified) | govulndb, fixed, 1.26.9, 1.27.2 | — |
| CVE-2026-56858 | stdlib (v1.24.6, G) | HIGH (source unspecified) | govulndb, fixed, 1.25.13, 1.26.6, 1.27.0-rc.3 | — |
| CVE-2026-56859 | stdlib (v1.24.6, G) | HIGH (source unspecified) | govulndb, fixed, 1.25.13, 1.26.6, 1.27.0-rc.3 | — |
| CVE-2026-56860 | stdlib (v1.24.6, G) | HIGH (source unspecified) | govulndb, fixed, 1.25.13, 1.26.6, 1.27.0-rc.3 | — |
| CVE-2026-56862 | stdlib (v1.24.6, G) | HIGH (source unspecified) | govulndb, fixed, 1.25.13, 1.26.6, 1.27.0-rc.3 | — |
| CVE-2026-56866 | stdlib (v1.24.6, G) | MEDIUM (source unspecified) | govulndb, fixed, 1.26.9, 1.27.2 | — |
| CVE-2026-5704 | tar (1.35+dfsg-3.1, O) | MEDIUM (nvd) | debian, affected, — | — |
| CVE-2026-57062 | dirmngr, gpg, gpg-agent, gpgconf, gpgsm (2.4.7-21+deb13u1+b5, O); gnupg, gnupg-l10n (2.4.7-21+deb13u1, O) | LOW (source unspecified) | debian, affected, — | — |
| CVE-2026-6653 | libxml2 (2.12.7+dfsg+really2.9.14-2.1+deb13u3, L) | CRITICAL (nvd) | debian, affected, — | — |
| CVE-2026-67693 | libgnutls30t64 (3.8.9-3+deb13u4, O) | LOW (debian) | debian, affected, — | — |
| CVE-2026-74860 | libxml2 (2.12.7+dfsg+really2.9.14-2.1+deb13u3, L) | HIGH (source unspecified) | debian, affected, — | — |
| CVE-2026-76642 | bsdutils (1:2.41.5-0+deb13u1, O); libblkid1, liblastlog2-2, libmount1, libsmartcols1, libuuid1, mount, util-linux (2.41.5-0+deb13u1, O); login (1:4.16.0-2+really2.41.5-0+deb13u1, O) | HIGH (source unspecified) | debian, affected, — | — |
| CVE-2026-76781 | libxml2 (2.12.7+dfsg+really2.9.14-2.1+deb13u3, L) | MEDIUM (source unspecified) | debian, affected, — | — |
| CVE-2026-78408 | bsdutils (1:2.41.5-0+deb13u1, O); libblkid1, liblastlog2-2, libmount1, libsmartcols1, libuuid1, mount, util-linux (2.41.5-0+deb13u1, O); login (1:4.16.0-2+really2.41.5-0+deb13u1, O) | HIGH (source unspecified) | debian, affected, — | — |
| CVE-2026-78409 | bsdutils (1:2.41.5-0+deb13u1, O); libblkid1, liblastlog2-2, libmount1, libsmartcols1, libuuid1, mount, util-linux (2.41.5-0+deb13u1, O); login (1:4.16.0-2+really2.41.5-0+deb13u1, O) | HIGH (source unspecified) | debian, affected, — | — |
| CVE-2026-78410 | bsdutils (1:2.41.5-0+deb13u1, O); libblkid1, liblastlog2-2, libmount1, libsmartcols1, libuuid1, mount, util-linux (2.41.5-0+deb13u1, O); login (1:4.16.0-2+really2.41.5-0+deb13u1, O) | HIGH (source unspecified) | debian, affected, — | — |
| CVE-2026-78659 | stdlib (v1.24.6, G) | MEDIUM (source unspecified) | govulndb, fixed, 1.26.9, 1.27.2 | — |
| CVE-2026-78660 | stdlib (v1.24.6, G) | MEDIUM (source unspecified) | govulndb, fixed, 1.26.9, 1.27.2 | — |
| CVE-2026-78663 | stdlib (v1.24.6, G) | MEDIUM (source unspecified) | govulndb, fixed, 1.26.9, 1.27.2 | — |
| CVE-2026-78667 | stdlib (v1.24.6, G) | HIGH (source unspecified) | govulndb, fixed, 1.26.9, 1.27.2 | — |
| CVE-2026-78669 | stdlib (v1.24.6, G) | HIGH (source unspecified) | govulndb, fixed, 1.26.9, 1.27.2 | — |
| CVE-2026-82560 | libperl5.40, perl, perl-base, perl-modules-5.40 (5.40.1-6+deb13u1, O) | MEDIUM (source unspecified) | debian, affected, — | — |
| CVE-2026-84243 | libc-bin (2.41-12+deb13u5, T); libc-l10n, locales (2.41-12+deb13u5, O); libc6 (2.41-12+deb13u5, L) | MEDIUM (source unspecified) | debian, affected, — | — |
| CVE-2026-84785 | libssl3t64 (3.5.9-1~deb13u1, L); openssl, openssl-provider-legacy (3.5.9-1~deb13u1, O) | LOW (source unspecified) | debian, fixed, 3.5.10-1~deb13u1 | libssl3t64, openssl, openssl-provider-legacy |
| CVE-2026-84786 | libssl3t64 (3.5.9-1~deb13u1, L); openssl, openssl-provider-legacy (3.5.9-1~deb13u1, O) | MEDIUM (source unspecified) | debian, fixed, 3.5.10-1~deb13u1 | libssl3t64, openssl, openssl-provider-legacy |
| CVE-2026-86138 | libxml2 (2.12.7+dfsg+really2.9.14-2.1+deb13u3, L) | HIGH (nvd) | debian, affected, — | — |
| CVE-2026-86140 | libxml2 (2.12.7+dfsg+really2.9.14-2.1+deb13u3, L) | HIGH (nvd) | debian, affected, — | — |
| CVE-2026-86141 | libxml2 (2.12.7+dfsg+really2.9.14-2.1+deb13u3, L) | LOW (nvd) | debian, affected, — | — |
| CVE-2026-86142 | libxml2 (2.12.7+dfsg+really2.9.14-2.1+deb13u3, L) | HIGH (nvd) | debian, affected, — | — |
| CVE-2026-86143 | libxml2 (2.12.7+dfsg+really2.9.14-2.1+deb13u3, L) | HIGH (nvd) | debian, affected, — | — |
| CVE-2026-86144 | libxml2 (2.12.7+dfsg+really2.9.14-2.1+deb13u3, L) | HIGH (nvd) | debian, affected, — | — |
| CVE-2026-88647 | libgnutls30t64 (3.8.9-3+deb13u4, O) | LOW (debian) | debian, affected, — | — |
| CVE-2026-88648 | libgnutls30t64 (3.8.9-3+deb13u4, O) | LOW (debian) | debian, affected, — | — |
| CVE-2026-88822 | libssl3t64 (3.5.9-1~deb13u1, L); openssl, openssl-provider-legacy (3.5.9-1~deb13u1, O) | LOW (source unspecified) | debian, fixed, 3.5.10-1~deb13u1 | libssl3t64, openssl, openssl-provider-legacy |
| CVE-2026-88823 | libssl3t64 (3.5.9-1~deb13u1, L); openssl, openssl-provider-legacy (3.5.9-1~deb13u1, O) | LOW (source unspecified) | debian, fixed, 3.5.10-1~deb13u1 | libssl3t64, openssl, openssl-provider-legacy |
| CVE-2026-91094 | dpkg (1.22.22, O) | UNKNOWN (source unspecified) | debian, affected, — | — |
| CVE-2026-94439 | stdlib (v1.24.6, G) | MEDIUM (source unspecified) | govulndb, fixed, 1.26.9, 1.27.2 | — |
| CVE-2026-94440 | stdlib (v1.24.6, G) | MEDIUM (source unspecified) | govulndb, fixed, 1.26.9, 1.27.2 | — |
| CVE-2026-94448 | stdlib (v1.24.6, G) | MEDIUM (source unspecified) | govulndb, fixed, 1.26.9, 1.27.2 | — |
| CVE-2026-95184 | libgnutls30t64 (3.8.9-3+deb13u4, O) | LOW (debian) | debian, affected, — | — |
| CVE-2026-95210 | libgnutls30t64 (3.8.9-3+deb13u4, O) | LOW (debian) | debian, affected, — | — |
| CVE-2026-9538 | libperl5.40, perl, perl-base, perl-modules-5.40 (5.40.1-6+deb13u1, O) | HIGH (nvd) | debian, fix_deferred, — | — |
| CVE-2026-95619 | gcc-14-base, libgcc-s1, libstdc++6 (14.2.0-19, O) | MEDIUM (source unspecified) | debian, affected, — | — |
| CVE-2026-95690 | libssl3t64 (3.5.9-1~deb13u1, L); openssl, openssl-provider-legacy (3.5.9-1~deb13u1, O) | MEDIUM (source unspecified) | debian, fix_deferred, — | — |
| CVE-2026-95691 | libssl3t64 (3.5.9-1~deb13u1, L); openssl, openssl-provider-legacy (3.5.9-1~deb13u1, O) | MEDIUM (source unspecified) | debian, fixed, 3.5.10-1~deb13u1 | libssl3t64, openssl, openssl-provider-legacy |
| CVE-2026-95692 | libssl3t64 (3.5.9-1~deb13u1, L); openssl, openssl-provider-legacy (3.5.9-1~deb13u1, O) | MEDIUM (source unspecified) | debian, fixed, 3.5.10-1~deb13u1 | libssl3t64, openssl, openssl-provider-legacy |
| CVE-2026-97030 | stdlib (v1.24.6, G) | MEDIUM (source unspecified) | govulndb, fixed, 1.26.9, 1.27.2 | — |
| CVE-2026-97031 | stdlib (v1.24.6, G) | HIGH (source unspecified) | govulndb, fixed, 1.26.9, 1.27.2 | — |
| CVE-2026-97032 | stdlib (v1.24.6, G) | MEDIUM (source unspecified) | govulndb, fixed, 1.26.9, 1.27.2 | — |
| CVE-2026-97054 | stdlib (v1.24.6, G) | MEDIUM (source unspecified) | govulndb, fixed, 1.26.11, 1.27.4 | — |
| TEMP-0000000-071C74 | liblzma5, xz-utils (5.8.1-1+deb13u2, O) | UNKNOWN (source unspecified) | debian, affected, — | — |
| TEMP-0000000-402D17 | libseccomp2 (2.6.0-2, O) | UNKNOWN (source unspecified) | debian, affected, — | — |
| TEMP-0000000-414660 | libseccomp2 (2.6.0-2, O) | UNKNOWN (source unspecified) | debian, affected, — | — |
| TEMP-0000000-43231F | libseccomp2 (2.6.0-2, O) | UNKNOWN (source unspecified) | debian, affected, — | — |
| TEMP-0000000-6EAC3E | liblzma5, xz-utils (5.8.1-1+deb13u2, O) | UNKNOWN (source unspecified) | debian, affected, — | — |
| TEMP-0000000-AE2C66 | libseccomp2 (2.6.0-2, O) | UNKNOWN (source unspecified) | debian, affected, — | — |
| TEMP-0000000-BA0480 | liblzma5, xz-utils (5.8.1-1+deb13u2, O) | UNKNOWN (source unspecified) | debian, affected, — | — |
| TEMP-0000000-ED49F3 | libseccomp2 (2.6.0-2, O) | UNKNOWN (source unspecified) | debian, affected, — | — |
| TEMP-0000000-F88C7E | libseccomp2 (2.6.0-2, O) | UNKNOWN (source unspecified) | debian, affected, — | — |
| TEMP-0000000-FCA4C0 | libseccomp2 (2.6.0-2, O) | UNKNOWN (source unspecified) | debian, affected, — | — |
| TEMP-0290435-0B57B5 | tar (1.35+dfsg-3.1, O) | LOW (debian) | debian, affected, — | — |
| TEMP-0517018-A83CE6 | sysvinit-utils (3.14-4, O) | LOW (debian) | debian, affected, — | — |
| TEMP-0628843-DBAD28 | login.defs, passwd (1:4.17.4-2, T) | LOW (debian) | debian, affected, — | — |
| TEMP-0841856-B18BAF | bash (5.2.37-2+b10, T) | LOW (debian) | debian, affected, — | — |

## Hosted confirmation

The [December 5 GitHub Actions run](https://github.com/ramyayr1212/cashback-detective/actions/runs/47459881417) built the reviewed PostgreSQL 17.12 Trixie image on Ubuntu 24.04 x64 with the same base digest and all seven precise Debian package updates. The smoke check passed. Trivy then completed and reported **413 distinct PostgreSQL matches, 114 blocking**. Those include two Critical, 90 High and 22 Unknown matches. The counts match the controlled local arm64 result. The hosted runner downloaded vulnerability data during the job. The local reduction from 456 to 413 matches and 122 to 114 blocking matches is measured with a frozen database. GitHub did not run a fresh baseline comparison, and the count agreement does not establish identical per-package or database inventories. The image audit failed, retaining the findings and existing severity gate.
