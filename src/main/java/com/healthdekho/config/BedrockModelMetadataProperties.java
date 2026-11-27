package com.healthdekho.config;

import java.util.ArrayList;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.util.StringUtils;

@ConfigurationProperties(prefix = "healthdekho.recommendation.model")
public record BedrockModelMetadataProperties(String id, String name, String version) {

    public BedrockModelMetadataProperties requireForPersistence() {
        var missing = new ArrayList<String>();
        if (!StringUtils.hasText(id)) {
            missing.add("BEDROCK_CONVERSE_MODEL");
        }
        if (!StringUtils.hasText(name)) {
            missing.add("BEDROCK_MODEL_NAME");
        }
        if (!StringUtils.hasText(version)) {
            missing.add("BEDROCK_MODEL_VERSION");
        }
        if (!missing.isEmpty()) {
            throw new BedrockModelConfigurationException("Recommendation persistence requires model configuration. Set "
                    + String.join(", ", missing) + ".");
        }
        return this;
    }
}
