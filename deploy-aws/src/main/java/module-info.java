/**
 * AWS deployment assembly module for Festival Tap.
 *
 * @since 1.0.0
 */
module com.festivaltap.deploy.aws {
    requires com.festivaltap.core.ports;
    requires com.festival.tap.core.domain;
    requires com.festivaltap.persistence.aws;
    requires com.festivaltap.ingress.aws;

    exports com.festivaltap.deploy.aws;
    exports com.festivaltap.deploy.aws.config;
    exports com.festivaltap.deploy.aws.factory;
}
