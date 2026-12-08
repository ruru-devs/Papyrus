# Papyrus Offline KaTeX Test Sheet

## Inline Math

Euler's identity $e^{i\pi} + 1 = 0$ blends five fundamental constants, and the quadratic roots are given by \(x = \frac{-b \pm \sqrt{b^2 - 4ac}}{2a}\).

## Display Math

$$
\int_{-\infty}^{\infty} e^{-x^2}\,dx = \sqrt{\pi}
$$

\[
\sum_{n=1}^{\infty} \frac{1}{n^2} = \frac{\pi^2}{6}, \qquad A = \begin{pmatrix} a & b \\ c & d \end{pmatrix}
\]

## Code Must Stay Literal

Inline code `$not_math$` and `\(x + y\)` must not render as KaTeX.

```tex
$$
\frac{1}{2} + \frac{1}{3} = \frac{5}{6}
$$
```
