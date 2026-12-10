package com.tvcontroller.ambient;

/** An endless generated sound. render() overwrites l and r with n samples in roughly [-1, 1]. */
interface Source {
    void render(float[] l, float[] r, int n);
}
