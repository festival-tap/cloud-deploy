package com.festivaltap.deploy.aws.factory;

import com.festivaltap.deploy.aws.config.AwsConfig;

/**
 * AWS application assembly factory stub.
 *
 * @since 1.0.0
 */
public final class AwsAppFactory {

    private final AwsConfig config;

    public AwsAppFactory(AwsConfig config) {
        this.config = config;
    }

    public AwsConfig config() {
        return config;
    }
}
