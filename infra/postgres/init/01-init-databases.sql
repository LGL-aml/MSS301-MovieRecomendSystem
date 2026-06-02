-- 01-init-databases.sql
-- Create multiple databases during PostgreSQL container initialization.
-- Note: The default postgres database is already created by the Docker image.

CREATE DATABASE movie_iam_db;
CREATE DATABASE movie_user_db;
CREATE DATABASE movie_movie_db;
CREATE DATABASE movie_interaction_db;
CREATE DATABASE movie_rating_db;
CREATE DATABASE movie_recommendation_db;
