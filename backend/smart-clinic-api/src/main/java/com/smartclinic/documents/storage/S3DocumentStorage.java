package com.smartclinic.documents.storage;

import com.smartclinic.config.AppProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.DefaultCredentialsProvider;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.S3Configuration;
import software.amazon.awssdk.services.s3.model.*;

import java.io.InputStream;
import java.net.URI;

/**
 * S3-compatible storage (AWS S3, MinIO, ...). Objects are written with server-side encryption
 * requested; on AWS configure a KMS key on the bucket. Credentials fall back to the default
 * AWS provider chain (instance role) when no static keys are configured.
 */
@Component
@ConditionalOnProperty(name = "app.storage.type", havingValue = "s3")
public class S3DocumentStorage implements DocumentStorage {
    private static final Logger log = LoggerFactory.getLogger(S3DocumentStorage.class);
    private final S3Client s3;
    private final String bucket;
    private final boolean minioLike;

    public S3DocumentStorage(AppProperties props) {
        var cfg = props.storage().s3();
        var builder = S3Client.builder()
                .region(Region.of(cfg.region()))
                .serviceConfiguration(S3Configuration.builder().pathStyleAccessEnabled(cfg.pathStyle()).build());
        if (cfg.endpoint() != null && !cfg.endpoint().isBlank()) {
            builder.endpointOverride(URI.create(cfg.endpoint()));
            // Self-hosted S3 (SeaweedFS in Kubernetes, MinIO): send/verify checksums only where S3 requires them.
            // Newer AWS SDKs add CRC checksums with chunked uploads by default, which not every S3-compatible store accepts.
            builder.requestChecksumCalculation(software.amazon.awssdk.core.checksums.RequestChecksumCalculation.WHEN_REQUIRED)
                   .responseChecksumValidation(software.amazon.awssdk.core.checksums.ResponseChecksumValidation.WHEN_REQUIRED);
        }
        if (cfg.accessKey() != null && !cfg.accessKey().isBlank()) {
            builder.credentialsProvider(StaticCredentialsProvider.create(AwsBasicCredentials.create(cfg.accessKey(), cfg.secretKey())));
        } else {
            builder.credentialsProvider(DefaultCredentialsProvider.create());
        }
        this.s3 = builder.build();
        this.bucket = cfg.bucket();
        this.minioLike = cfg.endpoint() != null && !cfg.endpoint().isBlank();
        if (cfg.createBucket()) ensureBucket();
        log.info("Document storage: S3 bucket '{}'{}", bucket, minioLike ? " at " + cfg.endpoint() : "");
    }

    private void ensureBucket() {
        try {
            s3.headBucket(HeadBucketRequest.builder().bucket(bucket).build());
        } catch (NoSuchBucketException e) {
            s3.createBucket(CreateBucketRequest.builder().bucket(bucket).build());
            log.info("Created bucket {}", bucket);
        } catch (S3Exception e) {
            if (e.statusCode() != 404) throw e;
            s3.createBucket(CreateBucketRequest.builder().bucket(bucket).build());
            log.info("Created bucket {}", bucket);
        }
    }

    @Override
    public void put(String key, InputStream content, long sizeBytes, String contentType) {
        var req = PutObjectRequest.builder().bucket(bucket).key(key).contentType(contentType);
        // MinIO without KMS rejects SSE headers; AWS buckets should enforce default encryption instead.
        if (!minioLike) req.serverSideEncryption(ServerSideEncryption.AWS_KMS);
        s3.putObject(req.build(), RequestBody.fromInputStream(content, sizeBytes));
    }

    @Override
    public InputStream get(String key) {
        return s3.getObject(GetObjectRequest.builder().bucket(bucket).key(key).build());
    }

    @Override
    public void delete(String key) {
        s3.deleteObject(DeleteObjectRequest.builder().bucket(bucket).key(key).build());
    }
}
