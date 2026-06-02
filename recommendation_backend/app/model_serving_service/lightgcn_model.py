import torch
import torch.nn.functional as F
from torch import nn


class LightGCN(nn.Module):
    def __init__(self, num_users: int, num_items: int, embedding_dim: int, num_layers: int) -> None:
        super().__init__()
        self.num_users = num_users
        self.num_items = num_items
        self.num_layers = num_layers
        self.user_embedding = nn.Embedding(num_users, embedding_dim)
        self.item_embedding = nn.Embedding(num_items, embedding_dim)
        nn.init.normal_(self.user_embedding.weight, std=0.1)
        nn.init.normal_(self.item_embedding.weight, std=0.1)

    def forward(self, adjacency: torch.Tensor) -> tuple[torch.Tensor, torch.Tensor]:
        all_embeddings = torch.cat([self.user_embedding.weight, self.item_embedding.weight], dim=0)
        embeddings = [all_embeddings]
        propagated = all_embeddings
        for _ in range(self.num_layers):
            propagated = torch.sparse.mm(adjacency, propagated)
            embeddings.append(propagated)
        final = torch.stack(embeddings, dim=0).mean(dim=0)
        users, items = torch.split(final, [self.num_users, self.num_items])
        return users, items


def bpr_loss(
    user_vectors: torch.Tensor,
    positive_vectors: torch.Tensor,
    negative_vectors: torch.Tensor,
    lambda_reg: float = 1e-4,
) -> torch.Tensor:
    positive_scores = (user_vectors * positive_vectors).sum(dim=1)
    negative_scores = (user_vectors * negative_vectors).sum(dim=1)
    ranking_loss = -F.logsigmoid(positive_scores - negative_scores).mean()
    reg_loss = (
        user_vectors.norm(2).pow(2)
        + positive_vectors.norm(2).pow(2)
        + negative_vectors.norm(2).pow(2)
    ) / user_vectors.shape[0]
    return ranking_loss + lambda_reg * reg_loss
