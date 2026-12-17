USE university_db;

CREATE TABLE IF NOT EXISTS Conversations (
    conversation_id    BIGINT AUTO_INCREMENT PRIMARY KEY,
    student_user_id    INT NOT NULL,
    instructor_user_id INT NOT NULL,
    created_at         TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at         TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    UNIQUE KEY uq_conversation_pair (student_user_id, instructor_user_id),
    CONSTRAINT fk_conv_student    FOREIGN KEY (student_user_id)    REFERENCES Users(user_id) ON DELETE CASCADE,
    CONSTRAINT fk_conv_instructor FOREIGN KEY (instructor_user_id) REFERENCES Users(user_id) ON DELETE CASCADE
);

CREATE TABLE IF NOT EXISTS Messages (
    message_id      BIGINT AUTO_INCREMENT PRIMARY KEY,
    conversation_id BIGINT NOT NULL,
    sender_user_id  INT NOT NULL,
    content         VARCHAR(2000) NOT NULL,
    sent_at         TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    is_read         BOOLEAN NOT NULL DEFAULT FALSE,
    read_at         TIMESTAMP NULL,
    INDEX idx_messages_conv_sent (conversation_id, sent_at DESC, message_id DESC),
    INDEX idx_messages_unread (conversation_id, sender_user_id, is_read),
    CONSTRAINT fk_msg_conv   FOREIGN KEY (conversation_id) REFERENCES Conversations(conversation_id) ON DELETE CASCADE,
    CONSTRAINT fk_msg_sender FOREIGN KEY (sender_user_id)  REFERENCES Users(user_id) ON DELETE CASCADE
);

CREATE TABLE IF NOT EXISTS Notifications (
    notification_id     BIGINT AUTO_INCREMENT PRIMARY KEY,
    recipient_user_id   INT NOT NULL,
    notification_type   ENUM('GRADE_PUBLISHED', 'COURSE_UPDATED', 'CHAT_MESSAGE') NOT NULL,
    title               VARCHAR(150) NOT NULL,
    description         VARCHAR(500) NOT NULL,
    related_entity_type VARCHAR(40) NULL,
    related_entity_id   BIGINT NULL,
    is_read             BOOLEAN NOT NULL DEFAULT FALSE,
    read_at             TIMESTAMP NULL,
    created_at          TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    INDEX idx_notif_recipient_created (recipient_user_id, created_at DESC, notification_id DESC),
    INDEX idx_notif_recipient_unread (recipient_user_id, is_read),
    CONSTRAINT fk_notif_recipient FOREIGN KEY (recipient_user_id) REFERENCES Users(user_id) ON DELETE CASCADE
);
