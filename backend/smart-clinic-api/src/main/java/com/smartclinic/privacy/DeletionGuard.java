package com.smartclinic.privacy;

import com.smartclinic.common.error.BusinessException;
import com.smartclinic.common.error.ErrorCode;
import org.springframework.stereotype.Component;

/**
 * While an account-deletion request is pending, the person can still read and download their data, but cannot add or
 * change it (that data would be deleted anyway, and edits would race the deletion). Cancelling the request unlocks it.
 */
@Component
public class DeletionGuard {
    private final DataRequestRepository requests;

    public DeletionGuard(DataRequestRepository requests) { this.requests = requests; }

    public boolean pending(String userId) {
        return requests.findFirstByUserIdAndStatus(userId, DataRequest.Status.PENDING).isPresent();
    }

    public void requireNotPending(String userId) {
        if (pending(userId)) {
            throw new BusinessException(ErrorCode.DELETION_PENDING,
                    "Your account is scheduled for deletion. Cancel the deletion request to make changes.");
        }
    }
}
