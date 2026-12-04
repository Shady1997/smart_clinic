package com.smartclinic.specialty;

import tools.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.List;

/**
 * Publishes the built-in templates in resources/specialty-templates. A version is inserted once and
 * never overwritten; shipping a higher version adds it next to the old one (historical visits keep theirs).
 */
@Component
public class PlatformTemplateSeeder implements ApplicationRunner {
    private static final Logger log = LoggerFactory.getLogger(PlatformTemplateSeeder.class);
    private final SpecialtyTemplateRepository templates;
    private final ObjectMapper mapper;

    public PlatformTemplateSeeder(SpecialtyTemplateRepository templates, ObjectMapper mapper) {
        this.templates = templates;
        this.mapper = mapper;
    }

    @Override
    public void run(ApplicationArguments args) throws Exception {
        var resources = new PathMatchingResourcePatternResolver().getResources("classpath:specialty-templates/*.json");
        int added = 0;
        for (var r : resources) {
            SpecialtyTemplate t;
            try (var in = r.getInputStream()) {
                t = mapper.readerFor(SpecialtyTemplate.class)
                        .without(tools.jackson.databind.DeserializationFeature.FAIL_ON_NULL_FOR_PRIMITIVES).readValue(in);
            }
            t.setOwnerKey(SpecialtyTemplateService.PLATFORM);
            t.setOrganizationId(null);
            if (templates.findByOwnerKeyAndCodeAndVersion(SpecialtyTemplateService.PLATFORM, t.getCode(), t.getVersion()).isPresent()) continue;
            var problems = TemplateValidator.definitionProblems(t);
            if (!problems.isEmpty()) {
                log.error("Built-in template {} v{} is invalid and was not loaded: {}", t.getCode(), t.getVersion(), problems);
                continue;
            }
            t.setStatus(SpecialtyTemplate.Status.PUBLISHED);
            t.setPublishedAt(Instant.now());
            t.setPublishedBy("platform");
            try {
                templates.insert(t);
                added++;
            } catch (DuplicateKeyException e) {
                // another instance published it at the same moment
            }
        }
        if (added > 0) log.info("Published {} built-in specialty template version(s)", added);
    }

}
