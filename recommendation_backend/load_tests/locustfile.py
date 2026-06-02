from locust import HttpUser, between, task


class RecommendationUser(HttpUser):
    wait_time = between(0.2, 1.0)
    token = "change-me"

    @property
    def headers(self) -> dict[str, str]:
        return {"Authorization": f"Bearer {self.token}"}

    @task(4)
    def cold_start_user_home_recommendations(self) -> None:
        self.client.get(
            "/recommendations/home?user_id=load_cold_user&limit=20",
            headers=self.headers,
            name="cold_start_user_home_recommendations",
        )

    @task(4)
    def active_user_home_recommendations(self) -> None:
        self.client.get(
            "/recommendations/home?user_id=load_active_user&limit=20",
            headers=self.headers,
            name="active_user_home_recommendations",
        )

    @task(2)
    def trending_recommendations(self) -> None:
        self.client.get(
            "/recommendations/trending?limit=20",
            headers=self.headers,
            name="trending_recommendations",
        )

    @task(2)
    def similar_movie_recommendations(self) -> None:
        self.client.get(
            "/recommendations/similar?movie_id=load_movie&limit=20",
            headers=self.headers,
            name="similar_movie_recommendations",
        )

    @task(2)
    def feedback_event_ingestion(self) -> None:
        self.client.post(
            "/recommendations/feedback",
            json={
                "event_id": f"load-{self.environment.runner.user_count}-{id(self)}",
                "request_id": "load-request",
                "user_id": "load_active_user",
                "movie_id": "load_movie",
                "event_type": "click",
                "position": 1,
            },
            headers=self.headers,
            name="feedback_event_ingestion",
        )
