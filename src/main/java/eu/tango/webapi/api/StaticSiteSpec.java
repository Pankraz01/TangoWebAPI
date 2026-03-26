package eu.tango.webapi.api;

import java.nio.file.Path;

public final class StaticSiteSpec {
    private final String jarAssetRoot;
    private final Path overrideDirectory;

    private StaticSiteSpec(Builder builder) {
        this.jarAssetRoot = builder.jarAssetRoot;
        this.overrideDirectory = builder.overrideDirectory;
    }

    public static Builder builder() {
        return new Builder();
    }

    public static StaticSiteSpec defaults() {
        return builder().build();
    }

    public String jarAssetRoot() {
        return jarAssetRoot;
    }

    public Path overrideDirectory() {
        return overrideDirectory;
    }

    public static final class Builder {
        private String jarAssetRoot = "assets/{modid}/web";
        private Path overrideDirectory;

        private Builder() {
        }

        public Builder jarAssetRoot(String jarAssetRoot) {
            this.jarAssetRoot = jarAssetRoot;
            return this;
        }

        public Builder overrideDirectory(Path overrideDirectory) {
            this.overrideDirectory = overrideDirectory;
            return this;
        }

        public StaticSiteSpec build() {
            return new StaticSiteSpec(this);
        }
    }
}
