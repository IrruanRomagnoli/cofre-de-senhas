#!/usr/bin/env python3
"""
Gera os gráficos do capítulo de Resultados a partir do CSV exportado pelo app.

Como usar:
  1. Rode o benchmark no app (botão de velocímetro na tela do cofre).
  2. Copie o arquivo 'benchmark_aes.csv' do celular para esta pasta.
     (No Android Studio: View > Tool Windows > Device Explorer >
      Android/data/com.example.cofresenhas/files/benchmark_aes.csv)
  3. Instale as dependências:  pip install pandas matplotlib
  4. Execute:  python plot_benchmark.py

Saída: dois arquivos PNG prontos para inserir na monografia.
"""

import sys
import pandas as pd
import matplotlib.pyplot as plt

CSV = "benchmark_aes.csv"

def main():
    try:
        df = pd.read_csv(CSV)
    except FileNotFoundError:
        print(f"Arquivo '{CSV}' não encontrado. Copie-o do celular para esta pasta.")
        sys.exit(1)

    tamanhos = list(dict.fromkeys(df["tamanho"]))   # preserva a ordem
    chaves = sorted(df["chave_bits"].unique())

    # ---- Gráfico 1: tempo de cifragem por tamanho de chave ----
    fig, ax = plt.subplots(figsize=(8, 5))
    largura = 0.25
    x = range(len(tamanhos))
    for i, k in enumerate(chaves):
        sub = df[df["chave_bits"] == k].set_index("tamanho").reindex(tamanhos)
        pos = [p + (i - 1) * largura for p in x]
        ax.bar(pos, sub["cifragem_ms_media"], largura,
               yerr=sub["cifragem_ms_desvio"], capsize=3, label=f"AES-{k}")
    ax.set_xticks(list(x))
    ax.set_xticklabels(tamanhos)
    ax.set_xlabel("Tamanho do dado")
    ax.set_ylabel("Tempo médio de cifragem (ms)")
    ax.set_title("Tempo de cifragem do AES por tamanho de chave")
    ax.legend()
    fig.tight_layout()
    fig.savefig("grafico_tempo_cifragem.png", dpi=200)
    print("Gerado: grafico_tempo_cifragem.png")

    # ---- Gráfico 2: throughput por tamanho de chave ----
    fig, ax = plt.subplots(figsize=(8, 5))
    for k in chaves:
        sub = df[df["chave_bits"] == k].set_index("tamanho").reindex(tamanhos)
        ax.plot(tamanhos, sub["throughput_mbps"], marker="o", label=f"AES-{k}")
    ax.set_xlabel("Tamanho do dado")
    ax.set_ylabel("Throughput (MB/s)")
    ax.set_title("Throughput do AES por tamanho de chave")
    ax.legend()
    fig.tight_layout()
    fig.savefig("grafico_throughput.png", dpi=200)
    print("Gerado: grafico_throughput.png")


if __name__ == "__main__":
    main()
