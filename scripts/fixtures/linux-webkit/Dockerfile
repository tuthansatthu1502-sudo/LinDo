FROM ubuntu:26.04

# Ubuntu's regional mirrors can briefly list superseded package files.
# If that happens on amd64, retry using a fresh index from the Azure Ubuntu mirror.
RUN set -eu; \
    install_deps() { \
        apt-get -o Acquire::Retries=3 update --error-on=any && \
        DEBIAN_FRONTEND=noninteractive apt-get -o Acquire::Retries=3 install -y --no-install-recommends \
            python3-gi python3-gi-cairo gir1.2-webkit2-4.1 xvfb xauth dbus-daemon fonts-noto-cjk fontconfig; \
    }; \
    if ! install_deps; then \
        test "$(dpkg --print-architecture)" = amd64; \
        sed -i -e 's|http://archive.ubuntu.com/ubuntu|http://azure.archive.ubuntu.com/ubuntu|g' \
               -e 's|http://security.ubuntu.com/ubuntu|http://azure.archive.ubuntu.com/ubuntu|g' \
               /etc/apt/sources.list.d/ubuntu.sources; \
        rm -rf /var/lib/apt/lists/*; \
        install_deps; \
    fi; \
    rm -rf /var/lib/apt/lists/*
