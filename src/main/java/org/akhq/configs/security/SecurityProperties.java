package org.akhq.configs.security;

import io.micronaut.context.annotation.ConfigurationProperties;
import io.micronaut.core.convert.format.MapFormat;
import io.micronaut.core.naming.conventions.StringConvention;
import lombok.Data;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

@ConfigurationProperties("akhq.security")
@Data
public class SecurityProperties {
    private List<BasicAuth> basicAuth = new ArrayList<>();
    private String defaultGroup;

    /**
     * Whether the AKHQ version is returned by the anonymous endpoint `/api/auths` and displayed in the UI.
     */
    private boolean exposeVersion = true;

    @MapFormat(keyFormat = StringConvention.RAW)
    private Map<String, List<Role>> roles;

    @MapFormat(keyFormat = StringConvention.RAW)
    private Map<String, List<Group>> groups;
}
