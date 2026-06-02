from fastapi import HTTPException, status


def model_not_ready() -> HTTPException:
    return HTTPException(status_code=status.HTTP_503_SERVICE_UNAVAILABLE, detail="MODEL_NOT_READY")


def user_not_in_model() -> HTTPException:
    return HTTPException(status_code=status.HTTP_404_NOT_FOUND, detail="USER_NOT_IN_MODEL")


def movie_not_found() -> HTTPException:
    return HTTPException(status_code=status.HTTP_404_NOT_FOUND, detail="MOVIE_NOT_FOUND")

