package com.healthdekho.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalStateException;

import java.util.HashMap;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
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

    private static final Map<String, Object> MODEL_ENVIRONMENT = Map.of(
            "BEDROCK_CONVERSE_MODEL", "test-inference-profile",
            "BEDROCK_MODEL_NAME", "Test model",
            "BEDROCK_MODEL_VERSION", "test-version");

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

    @Test
    void bindsAllModelMetadataAndUsesTheConfiguredConverseModelId() {
        runner(MODEL_ENVIRONMENT).run(context -> {
            assertThat(context).hasSingleBean(BedrockModelMetadataProperties.class);
            var metadata = context.getBean(BedrockModelMetadataProperties.class).requireForPersistence();
            assertThat(metadata.id()).isEqualTo(context.getBean(ChatModel.class).getDefaultOptions().getModel())
                    .isEqualTo("test-inference-profile");
            assertThat(metadata.name()).isEqualTo("Test model");
            assertThat(metadata.version()).isEqualTo("test-version");
        });
    }

    @ParameterizedTest
    @ValueSource(strings = {"BEDROCK_CONVERSE_MODEL", "BEDROCK_MODEL_NAME", "BEDROCK_MODEL_VERSION"})
    void reportsEachMissingValueOnlyWhenMetadataIsRequiredForPersistence(String missingVariable) {
        var environment = new HashMap<>(MODEL_ENVIRONMENT);
        environment.remove(missingVariable);

        runner(environment).run(context -> {
            assertThat(context).hasNotFailed();
            var metadata = context.getBean(BedrockModelMetadataProperties.class);
            assertThatIllegalStateException().isThrownBy(metadata::requireForPersistence)
                    .withMessage("Recommendation persistence requires model configuration. Set %s.", missingVariable);
        });
    }

    @Test
    void allowsStartupWithAllValuesUnsetAndReportsAllMissingValuesAtOnce() {
        runner(Map.of()).run(context -> {
            assertThat(context).hasNotFailed();
            var metadata = context.getBean(BedrockModelMetadataProperties.class);
            assertThatIllegalStateException().isThrownBy(metadata::requireForPersistence)
                    .withMessage("Recommendation persistence requires model configuration. Set "
                            + "BEDROCK_CONVERSE_MODEL, BEDROCK_MODEL_NAME, BEDROCK_MODEL_VERSION.");
        });
    }

    private ApplicationContextRunner runner(Map<String, Object> environment) {
        return new ApplicationContextRunner()
                .withUserConfiguration(BedrockModelMetadataConfiguration.class)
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
