package com.healthdekho.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;

import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.model.bedrock.converse.autoconfigure.BedrockConverseProxyChatAutoConfiguration;
import org.springframework.ai.model.tool.autoconfigure.ToolCallingAutoConfiguration;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.ConfigDataApplicationContextInitializer;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.core.env.StandardEnvironment;
import org.springframework.core.env.SystemEnvironmentPropertySource;

import software.amazon.awssdk.auth.credentials.AwsCredentialsProvider;
import software.amazon.awssdk.auth.credentials.DefaultCredentialsProvider;
import software.amazon.awssdk.regions.providers.AwsRegionProvider;

class BedrockConverseConfigurationTests {

    @Test
    void startsWithoutAModelIdAndUsesTheDefaultAwsCredentialChain() {
        runner(Map.of()).run(context -> {
            assertThat(context).hasSingleBean(ChatModel.class)
                    .hasSingleBean(AwsCredentialsProvider.class);
            assertThat(context.getBean(ChatModel.class).getDefaultOptions().getModel()).isBlank();
            assertThat(context.getBean(AwsRegionProvider.class).getRegion().id()).isEqualTo("ap-south-1");
            assertThat(context.getBean(AwsCredentialsProvider.class)).isInstanceOf(DefaultCredentialsProvider.class);
        });
    }

    @Test
    void readsTheRegionAndModelFromEnvironmentVariables() {
        runner(Map.of("AWS_REGION", "us-west-2", "BEDROCK_CONVERSE_MODEL", "test-inference-profile"))
                .run(context -> {
                    assertThat(context.getBean(ChatModel.class).getDefaultOptions().getModel())
                            .isEqualTo("test-inference-profile");
                    assertThat(context.getBean(AwsRegionProvider.class).getRegion().id()).isEqualTo("us-west-2");
                });
    }

    private ApplicationContextRunner runner(Map<String, Object> environment) {
        return new ApplicationContextRunner()
                .withConfiguration(AutoConfigurations.of(ToolCallingAutoConfiguration.class,
                        BedrockConverseProxyChatAutoConfiguration.class))
                .withInitializer(context -> {
                    String sourceName = StandardEnvironment.SYSTEM_ENVIRONMENT_PROPERTY_SOURCE_NAME;
                    context.getEnvironment().getPropertySources()
                            .replace(sourceName, new SystemEnvironmentPropertySource(sourceName, environment));
                    new ConfigDataApplicationContextInitializer().initialize(context);
                });
    }
}
