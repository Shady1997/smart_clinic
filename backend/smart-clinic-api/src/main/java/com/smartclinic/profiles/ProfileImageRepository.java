package com.smartclinic.profiles;

import org.springframework.data.mongodb.repository.MongoRepository;

import java.util.List;

public interface ProfileImageRepository extends MongoRepository<ProfileImage, String> {
    List<ProfileImage> findByOwnerTypeAndOwnerId(ProfileImage.OwnerType ownerType, String ownerId);
}
