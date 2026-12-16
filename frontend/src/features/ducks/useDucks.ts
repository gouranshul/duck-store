import { keepPreviousData, useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { addDuck, deleteDuck, getDuck, listDucks, updateDuck, type ListParams } from '../../api/ducks';
import type { ApiError } from '../../api/client';
import type { Duck, DuckChanges, NewDuck } from '../../api/types';

const DUCKS = ['ducks'] as const;

export function useDuckList(params: ListParams) {
  return useQuery({
    queryKey: [...DUCKS, 'list', params],
    queryFn: () => listDucks(params),
    // Keep showing the current page while the next one loads, so the table does not flash.
    placeholderData: keepPreviousData,
  });
}

/** Every change refreshes all duck lists, since sorting and paging may move rows. */
function useRefreshDucks() {
  const client = useQueryClient();
  return () => client.invalidateQueries({ queryKey: DUCKS });
}

export function useAddDuck() {
  const refresh = useRefreshDucks();
  return useMutation<Duck, ApiError, { duck: NewDuck; idempotencyKey: string }>({
    mutationFn: ({ duck, idempotencyKey }) => addDuck(duck, idempotencyKey),
    onSuccess: refresh,
  });
}

export function useUpdateDuck() {
  const refresh = useRefreshDucks();
  return useMutation<Duck, ApiError, { id: number; version: number; changes: DuckChanges }>({
    mutationFn: ({ id, version, changes }) => updateDuck(id, version, changes),
    onSuccess: refresh,
  });
}

export function useDeleteDuck() {
  const refresh = useRefreshDucks();
  return useMutation<void, ApiError, number>({
    mutationFn: (id) => deleteDuck(id),
    onSettled: refresh,
  });
}

export function useReloadDuck() {
  return useMutation<Duck, ApiError, number>({ mutationFn: (id) => getDuck(id) });
}
