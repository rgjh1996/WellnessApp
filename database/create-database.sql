CREATE DATABASE IF NOT EXISTS wellness_ca CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;   -- Create the isolated solution database; author: ryan.
CREATE USER IF NOT EXISTS 'wellness_app'@'127.0.0.1' IDENTIFIED BY 'CHANGE_THIS_PASSWORD';    -- Choose your own database password before running.
GRANT ALL PRIVILEGES ON wellness_ca.* TO 'wellness_app'@'127.0.0.1';                          -- Restrict the application account to this database.
